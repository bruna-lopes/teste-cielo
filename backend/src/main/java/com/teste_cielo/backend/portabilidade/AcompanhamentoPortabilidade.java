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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

@Component
@Profile("!central")
public class AcompanhamentoPortabilidade {
    private static final Logger LOG = LoggerFactory.getLogger(AcompanhamentoPortabilidade.class);

    private final AcompanhamentoRepository dados;
    private final CentralHttpClient central;
    private final PortabilidadeService portabilidades;
    private final ObjectMapper json;

    public AcompanhamentoPortabilidade(AcompanhamentoRepository dados, CentralHttpClient central,
                                       PortabilidadeService portabilidades, ObjectMapper json) {
        this.dados = dados;
        this.central = central;
        this.portabilidades = portabilidades;
        this.json = json;
    }

    @Scheduled(fixedDelayString = "${portabilidade.envio.tick-ms:1000}")
    public void recuperarEnvios() {
        for (var envio : dados.enviosPendentes(Instant.now())) {
            try {
                portabilidades.recuperar(envio);
            } catch (RuntimeException e) {
                LOG.error("Não foi possível persistir a tentativa de envio da operação {}.", envio.chave(), e);
            }
        }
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
        CentralHttpClient.Consulta consulta;
        try {
            consulta = central.consultarPortabilidade(operacao.protocolo());
        } catch (ResponseStatusException e) {
            dados.reagendar(operacao, Instant.now().plusSeconds(backoff),
                    "Falha na consulta à Central (HTTP " + e.getStatusCode().value() + "). Nova tentativa agendada.");
            return;
        }

        var resultado = consulta.resultado();
        if (resultado.status() == Situacao.PENDENTE) {
            Instant agora = Instant.now();
            dados.reagendar(operacao, agora.plusSeconds(Math.max(backoff, segundosSolicitados(consulta.retryAfter(), agora))), null);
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
