package com.teste_cielo.backend.controller;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import com.teste_cielo.backend.contrato.AgendaContrato.SolicitacaoOptIn;
import com.teste_cielo.backend.contrato.CentralHttpContrato;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.Situacao;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.Solicitacao;
import com.teste_cielo.backend.dominio.FalhaAplicacao;
import com.teste_cielo.backend.infra.central.AssinaturaCentral;
import com.teste_cielo.backend.service.CentralSimuladaService;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@RestController
@RequestMapping(CentralHttpContrato.BASE_CENTRAL)
@ConditionalOnProperty(prefix = "central.mock", name = "enabled", havingValue = "true")
public class CentralAgendaMockController {
    private final CentralSimuladaService central;
    private final AssinaturaCentral hmac;
    private final ObjectMapper json;
    private final long atrasoPrimeiroRecibo;
    private final boolean perderPrimeiraResposta;

    public CentralAgendaMockController(CentralSimuladaService central, AssinaturaCentral hmac, ObjectMapper json,
            @Value("${central.mock.atraso-primeiro-recibo-ms:0}") long atrasoPrimeiroRecibo,
            @Value("${central.mock.perder-primeira-resposta:false}") boolean perderPrimeiraResposta) {
        if (atrasoPrimeiroRecibo < 0) {
            throw new IllegalArgumentException("O atraso do primeiro recibo deve ser não negativo.");
        }
        this.central = central;
        this.hmac = hmac;
        this.json = json;
        this.atrasoPrimeiroRecibo = atrasoPrimeiroRecibo;
        this.perderPrimeiraResposta = perderPrimeiraResposta;
    }

    @PostMapping(value = CentralHttpContrato.CAMINHO_OPERACOES, consumes = MediaType.APPLICATION_JSON_VALUE)
    public CompletableFuture<ResponseEntity<byte[]>> registrarPortabilidade(@RequestHeader(CentralHttpContrato.IDEMPOTENCIA) UUID chave,
            @RequestHeader(value = CentralHttpContrato.ASSINATURA, required = false) String assinatura,
            @RequestBody byte[] corpo) {
        if (!hmac.verificar(CentralHttpContrato.ENVIO, chave, corpo, assinatura)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Assinatura inválida.");
        }
        CentralSimuladaService.RegistroPortabilidade registro;
        try {
            Solicitacao pedido = json.readValue(corpo, Solicitacao.class);
            registro = central.registrarPortabilidade(chave, pedido);
        } catch (JacksonException e) {
            return CompletableFuture.completedFuture(respostaAssinada(CentralHttpContrato.ENVIO, chave,
                    HttpStatus.BAD_REQUEST, Map.of("mensagem", "Solicitação inválida.")));
        } catch (FalhaAplicacao e) {
            return CompletableFuture.completedFuture(respostaAssinada(CentralHttpContrato.ENVIO, chave,
                    FalhasHttp.status(e.tipo()), Map.of("mensagem", e.getMessage())));
        }
        if (registro.gravada() && perderPrimeiraResposta) {
            return CompletableFuture.completedFuture(respostaAssinada(CentralHttpContrato.ENVIO, chave,
                    HttpStatus.GATEWAY_TIMEOUT, Map.of("mensagem", "Tempo limite de resposta da Central excedido.")));
        }
        byte[] recibo = json.writeValueAsBytes(registro.recibo());
        var resposta = ResponseEntity.accepted().contentType(MediaType.APPLICATION_JSON)
                .header(CentralHttpContrato.ASSINATURA, hmac.assinar(CentralHttpContrato.ACEITE, chave, recibo))
                .body(recibo);
        if (registro.gravada() && atrasoPrimeiroRecibo > 0) {
            return CompletableFuture.supplyAsync(() -> resposta,
                    CompletableFuture.delayedExecutor(atrasoPrimeiroRecibo, TimeUnit.MILLISECONDS));
        }
        return CompletableFuture.completedFuture(resposta);
    }

    @GetMapping(CentralHttpContrato.CAMINHO_OPERACOES + "/{protocolo}")
    public ResponseEntity<byte[]> consultarPortabilidade(@PathVariable("protocolo") UUID protocolo,
            @RequestHeader(value = CentralHttpContrato.ASSINATURA, required = false) String assinatura) {
        if (!hmac.verificar(CentralHttpContrato.CONSULTA, protocolo, new byte[0], assinatura)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Assinatura inválida.");
        }
        var resultado = central.consultarPortabilidade(protocolo);
        byte[] corpo = json.writeValueAsBytes(resultado);
        var resposta = ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON)
                .header(CentralHttpContrato.ASSINATURA, hmac.assinar(CentralHttpContrato.RESULTADO, protocolo, corpo));
        if (resultado.status() == Situacao.PENDENTE) resposta.header(HttpHeaders.RETRY_AFTER, "2");
        return resposta.body(corpo);
    }

    @PostMapping(value = CentralHttpContrato.CAMINHO_AUTORIZACOES, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<byte[]> autorizar(@RequestHeader(value = CentralHttpContrato.REQUISICAO_ID, required = false) UUID id,
            @RequestHeader(value = CentralHttpContrato.ASSINATURA, required = false) String assinatura,
            @RequestBody byte[] corpo) {
        exigirAssinatura(CentralHttpContrato.OPT_IN, id, corpo, assinatura);
        return responderAgenda(CentralHttpContrato.OPT_IN, id, () -> {
            SolicitacaoOptIn solicitacao;
            try {
                solicitacao = json.readValue(corpo, SolicitacaoOptIn.class);
            } catch (JacksonException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Solicitação inválida.", e);
            }
            var resultado = central.autorizar(solicitacao);
            return ResponseEntity.status(resultado.criada() ? HttpStatus.CREATED : HttpStatus.OK)
                    .body(resultado.autorizacao());
        });
    }

    @GetMapping(CentralHttpContrato.CAMINHO_AGENDA)
    public ResponseEntity<byte[]> consultarAgenda(@PathVariable("beneficiarioId") String beneficiarioId,
            @RequestParam("convenioId") String convenioId,
            @RequestHeader(value = CentralHttpContrato.REQUISICAO_ID, required = false) UUID id,
            @RequestHeader(value = CentralHttpContrato.ASSINATURA, required = false) String assinatura) {
        byte[] identificacao = json.writeValueAsBytes(new SolicitacaoOptIn(beneficiarioId, convenioId));
        exigirAssinatura(CentralHttpContrato.AGENDA, id, identificacao, assinatura);
        return responderAgenda(CentralHttpContrato.AGENDA, id, () -> ResponseEntity.ok(central.consultarParcelas(beneficiarioId, convenioId)));
    }

    private void exigirAssinatura(String operacao, UUID id, byte[] corpo, String assinatura) {
        if (id == null || !hmac.verificar(operacao, id, corpo, assinatura)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Assinatura inválida.");
        }
    }

    private ResponseEntity<byte[]> responderAgenda(String operacao, UUID id, Supplier<ResponseEntity<?>> executar) {
        ResponseEntity<?> resposta;
        try {
            resposta = executar.get();
        } catch (FalhaAplicacao e) {
            resposta = ResponseEntity.status(FalhasHttp.status(e.tipo())).body(Map.of("mensagem", e.getMessage()));
        } catch (ResponseStatusException e) {
            resposta = ResponseEntity.status(e.getStatusCode()).body(Map.of("mensagem", e.getReason()));
        }
        return respostaAssinada(operacao, id, resposta.getStatusCode(), resposta.getBody());
    }

    private ResponseEntity<byte[]> respostaAssinada(String operacao, UUID id, HttpStatusCode status, Object conteudo) {
        byte[] corpo = json.writeValueAsBytes(conteudo);
        String contexto = CentralHttpContrato.contextoResposta(operacao, status.value());
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON)
                .header(CentralHttpContrato.ASSINATURA, hmac.assinar(contexto, id, corpo))
                .body(corpo);
    }
}
