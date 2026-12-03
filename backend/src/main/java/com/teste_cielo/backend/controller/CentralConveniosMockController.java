package com.teste_cielo.backend.controller;

import java.net.URI;
import java.util.Map;
import java.util.UUID;

import com.teste_cielo.backend.contrato.CentralHttpContrato;
import com.teste_cielo.backend.contrato.DiagnosticoCentralContrato.Falha;
import com.teste_cielo.backend.contrato.DiagnosticoCentralContrato.Resultado;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.Situacao;
import com.teste_cielo.backend.service.CentralSimuladaService;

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
@ConditionalOnProperty(prefix = "central.mock", name = "enabled", havingValue = "true")
@RequestMapping(CentralConveniosMockController.CAMINHO)
public class CentralConveniosMockController {
    static final String CAMINHO = CentralHttpContrato.BASE_CENTRAL + "/portabilidades";

    private final long timeoutMillis;
    private final CentralSimuladaService central;

    public CentralConveniosMockController(CentralSimuladaService central,
            @Value("${central.mock.timeout-ms:10000}") long timeoutMillis) {
        if (timeoutMillis <= 0) {
            throw new IllegalArgumentException("O timeout deve ser de pelo menos 1 ms.");
        }
        this.timeoutMillis = timeoutMillis;
        this.central = central;
    }

    @PostMapping
    public DeferredResult<ResponseEntity<?>> registrar(@RequestParam(name = "falha", defaultValue = "NENHUMA") Falha falha) {
        if (falha == Falha.TIMEOUT) {
            return new DeferredResult<>(timeoutMillis, ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT)
                    .body(Map.of("mensagem", "Tempo limite de resposta da Central excedido.")));
        }

        UUID protocolo = central.registrarDiagnostico(falha == Falha.REJEICAO);

        DeferredResult<ResponseEntity<?>> resultado = new DeferredResult<>();
        resultado.setResult(ResponseEntity.accepted()
                .location(URI.create(CAMINHO + "/" + protocolo))
                .body(new Resultado(protocolo, Situacao.PENDENTE)));
        return resultado;
    }

    @GetMapping("/{protocolo}")
    public ResponseEntity<Resultado> consultar(@PathVariable("protocolo") UUID protocolo) {
        return central.consultarStatus(protocolo)
                .map(status -> ResponseEntity.ok(new Resultado(protocolo, status)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
