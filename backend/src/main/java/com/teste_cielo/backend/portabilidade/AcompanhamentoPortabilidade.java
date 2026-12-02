package com.teste_cielo.backend.portabilidade;

import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

import com.teste_cielo.backend.central.CentralHttpClient;
import com.teste_cielo.backend.portabilidade.AcompanhamentoRepository.ConsultaPendente;
import com.teste_cielo.backend.portabilidade.PortabilidadeContrato.Situacao;
import com.teste_cielo.backend.portabilidade.PortabilidadeContrato.Solicitacao;
import com.teste_cielo.backend.portabilidade.PortabilidadeContrato.StatusCentral;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Component
@Profile("!central")
public class AcompanhamentoPortabilidade {
    private static final Logger LOG = LoggerFactory.getLogger(AcompanhamentoPortabilidade.class);
    private static final byte[] SEM_CORPO = new byte[0];

    private final AcompanhamentoRepository dados;
    private final CentralHttpClient central;
    private final AssinaturaCentral hmac;
    private final ObjectMapper json;

    public AcompanhamentoPortabilidade(AcompanhamentoRepository dados, CentralHttpClient central,
                                       AssinaturaCentral hmac, ObjectMapper json) {
        this.dados = dados;
        this.central = central;
        this.hmac = hmac;
        this.json = json;
    }

    @Scheduled(fixedDelayString = "${portabilidade.poll.tick-ms:1000}")
    public void consultarPendentes() {
        for (ConsultaPendente operacao : dados.pendentes(Instant.now())) {
            try {
                consultar(operacao);
            } catch (RuntimeException e) {
                LOG.error("Não foi possível persistir a consulta do protocolo {}.", operacao.protocolo(), e);
            }
        }
    }

    private void consultar(ConsultaPendente operacao) {
        long backoff = Math.min(60, 2L << Math.min(operacao.tentativas(), 5));
        StatusCentral resultado;
        String retryAfter;
        try {
            var protocolo = operacao.protocolo();
            var resposta = central.chamar(http -> http.get()
                    .uri("/mock/central-convenios/operacoes-portabilidade/{protocolo}", protocolo)
                    .header(PortabilidadeContrato.ASSINATURA, hmac.assinar(PortabilidadeContrato.CONSULTA, protocolo, SEM_CORPO))
                    .retrieve().toEntity(byte[].class));
            if (resposta.getStatusCode().value() != 200
                    || !hmac.verificar(PortabilidadeContrato.RESULTADO, protocolo, resposta.getBody(),
                    resposta.getHeaders().getFirst(PortabilidadeContrato.ASSINATURA))) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Resposta da Central sem assinatura válida.");
            }
            resultado = json.readValue(resposta.getBody(), StatusCentral.class);
            if (resultado == null || resultado.status() == null || (resultado.status() == Situacao.REJEITADA
                    && (resultado.motivoRejeicao() == null || resultado.motivoRejeicao().isBlank()))) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Status inválido da Central.");
            }
            retryAfter = resposta.getHeaders().getFirst("Retry-After");
        } catch (ResponseStatusException e) {
            dados.reagendar(operacao, Instant.now().plusSeconds(backoff),
                    "Falha na consulta à Central (HTTP " + e.getStatusCode().value() + "). Nova tentativa agendada.");
            return;
        } catch (JacksonException e) {
            dados.reagendar(operacao, Instant.now().plusSeconds(backoff),
                    "Formato de resposta inválido. Nova tentativa agendada.");
            return;
        }

        if (resultado.status() == Situacao.PENDENTE) {
            Instant agora = Instant.now();
            dados.reagendar(operacao, agora.plusSeconds(Math.max(backoff, segundosSolicitados(retryAfter, agora))), null);
        } else {
            dados.finalizar(operacao, resultado, json.readValue(operacao.solicitacao(), Solicitacao.class));
        }
    }

    private long segundosSolicitados(String retryAfter, Instant agora) {
        if (retryAfter == null) return 0;
        try {
            return Math.min(Duration.ofDays(1).toSeconds(), Long.parseLong(retryAfter));
        } catch (NumberFormatException e) {
            try {
                Instant data = ZonedDateTime.parse(retryAfter, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
                return Math.min(Duration.ofDays(1).toSeconds(), Duration.between(agora, data).toSeconds() + 1);
            } catch (DateTimeParseException invalido) {
                return 0;
            }
        }
    }
}
