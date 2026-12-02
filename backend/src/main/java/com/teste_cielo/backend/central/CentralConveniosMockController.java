package com.teste_cielo.backend.central;

import java.net.URI;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.async.DeferredResult;

@RestController
@ConditionalOnProperty(prefix = "central.mock", name = "enabled", havingValue = "true", matchIfMissing = true)
@RequestMapping(CentralConveniosMockController.CAMINHO)
public class CentralConveniosMockController {
    static final String CAMINHO = "/mock/central-convenios/portabilidades";

    private final long atrasoConfirmacaoMillis;
    private final long timeoutMillis;
    private final PortabilidadeRepository portabilidades;

    public CentralConveniosMockController(
            PortabilidadeRepository portabilidades,
            @Value("${central.mock.atraso-confirmacao-ms:5000}") long atrasoConfirmacaoMillis,
            @Value("${central.mock.timeout-ms:10000}") long timeoutMillis) {
        if (atrasoConfirmacaoMillis < 0 || timeoutMillis <= 0) {
            throw new IllegalArgumentException("O atraso deve ser não negativo e o timeout deve ser de pelo menos 1 ms.");
        }
        this.atrasoConfirmacaoMillis = atrasoConfirmacaoMillis;
        this.timeoutMillis = timeoutMillis;
        this.portabilidades = portabilidades;
    }

    @PostMapping
    public DeferredResult<ResponseEntity<?>> registrar(@RequestParam(name = "falha", defaultValue = "NENHUMA") Falha falha) {
        if (falha == Falha.TIMEOUT) {
            return new DeferredResult<>(timeoutMillis, ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT)
                    .body(Map.of("mensagem", "Tempo limite de resposta da Central excedido.")));
        }

        UUID protocolo = UUID.randomUUID();
        Status statusFinal = falha == Falha.REJEICAO ? Status.REJEITADA : Status.CONFIRMADA;
        Instant criadaEm = Instant.now();
        portabilidades.registrar(protocolo, criadaEm, criadaEm.plusMillis(atrasoConfirmacaoMillis), statusFinal);

        DeferredResult<ResponseEntity<?>> resultado = new DeferredResult<>();
        resultado.setResult(ResponseEntity.accepted()
                .location(URI.create(CAMINHO + "/" + protocolo))
                .body(new Situacao(protocolo, Status.PENDENTE)));
        return resultado;
    }

    @GetMapping("/{protocolo}")
    public ResponseEntity<Situacao> consultar(@PathVariable("protocolo") UUID protocolo) {
        return portabilidades.consultarStatus(protocolo, Instant.now())
                .map(status -> ResponseEntity.ok(new Situacao(protocolo, status)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    public enum Falha { NENHUMA, TIMEOUT, REJEICAO }

    public enum Status { PENDENTE, CONFIRMADA, REJEITADA }

    public record Situacao(UUID protocolo, Status status) {}
}
