package com.teste_cielo.backend.central;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.teste_cielo.backend.agenda.AgendaContrato.Autorizacao;
import com.teste_cielo.backend.agenda.AgendaContrato.Parcela;
import com.teste_cielo.backend.agenda.AgendaContrato.SolicitacaoOptIn;
import com.teste_cielo.backend.agenda.AgendaContrato.StatusParcela;
import com.teste_cielo.backend.portabilidade.AssinaturaCentral;
import com.teste_cielo.backend.portabilidade.PortabilidadeContrato;
import com.teste_cielo.backend.portabilidade.PortabilidadeContrato.Recibo;
import com.teste_cielo.backend.portabilidade.PortabilidadeContrato.Solicitacao;
import com.teste_cielo.backend.portabilidade.PortabilidadeContrato.Situacao;
import com.teste_cielo.backend.portabilidade.PortabilidadeContrato.StatusCentral;
import com.teste_cielo.backend.central.CentralConveniosMockController.Status;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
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
@RequestMapping("/mock/central-convenios")
@ConditionalOnProperty(prefix = "central.mock", name = "enabled", havingValue = "true", matchIfMissing = true)
public class CentralAgendaMockController {
    private static final Map<String, Map<String, List<ParcelaExemplo>>> AGENDA_DEMO = Map.of(
            "BEN-001", Map.of(
                    "CONV-A", List.of(
                            new ParcelaExemplo("P-101", new BigDecimal("180.00"), 30, StatusParcela.ABERTA),
                            new ParcelaExemplo("P-102", new BigDecimal("180.00"), 60, StatusParcela.ABERTA),
                            new ParcelaExemplo("P-104", new BigDecimal("95.00"), 90, StatusParcela.PORTADA)),
                    "CONV-B", List.of(
                            new ParcelaExemplo("P-103", new BigDecimal("95.00"), 45, StatusParcela.ABERTA))),
            "BEN-002", Map.of("CONV-A", List.of(
                    new ParcelaExemplo("P-201", new BigDecimal("120.00"), 20, StatusParcela.ABERTA),
                    new ParcelaExemplo("P-202", new BigDecimal("155.50"), 50, StatusParcela.ABERTA),
                    new ParcelaExemplo("P-203", new BigDecimal("80.00"), 80, StatusParcela.PORTADA))));

    private final JdbcClient jdbc;
    private final PortabilidadeRepository portabilidades;
    private final AssinaturaCentral hmac;
    private final ObjectMapper json;
    private final long atrasoConfirmacao;
    private final boolean perderPrimeiraResposta;
    private final Status resultadoPortabilidade;

    public CentralAgendaMockController(JdbcClient jdbc, PortabilidadeRepository portabilidades, AssinaturaCentral hmac,
                                       ObjectMapper json,
                                       @Value("${central.mock.atraso-confirmacao-ms:5000}") long atrasoConfirmacao,
                                       @Value("${central.mock.perder-primeira-resposta:false}") boolean perderPrimeiraResposta,
                                       @Value("${central.mock.resultado-portabilidade:CONFIRMADA}") Status resultadoPortabilidade) {
        this.jdbc = jdbc;
        this.portabilidades = portabilidades;
        this.hmac = hmac;
        this.json = json;
        this.atrasoConfirmacao = atrasoConfirmacao;
        this.perderPrimeiraResposta = perderPrimeiraResposta;
        if (resultadoPortabilidade == Status.PENDENTE) {
            throw new IllegalArgumentException("Configure CONFIRMADA ou REJEITADA para o resultado da portabilidade.");
        }
        this.resultadoPortabilidade = resultadoPortabilidade;
    }

    @PostMapping(value = "/operacoes-portabilidade", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<byte[]> registrarPortabilidade(@RequestHeader(PortabilidadeContrato.IDEMPOTENCIA) UUID chave,
            @RequestHeader(value = PortabilidadeContrato.ASSINATURA, required = false) String assinatura,
            @RequestBody byte[] corpo) {
        if (!hmac.verificar(PortabilidadeContrato.ENVIO, chave, corpo, assinatura)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Assinatura inválida.");
        }
        Solicitacao pedido;
        try {
            pedido = PortabilidadeContrato.normalizar(json.readValue(corpo, Solicitacao.class));
        } catch (JacksonException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Solicitação inválida.", e);
        }
        String hash = AssinaturaCentral.hash(json.writeValueAsBytes(pedido));
        var registro = portabilidades.consultarRegistro(chave);
        if (registro.isEmpty()) {
            PortabilidadeContrato.exigirParcelasElegiveis(consultarAgenda(pedido.beneficiarioId(), pedido.convenioId()), pedido);
            Instant agora = Instant.now();
            boolean gravada = portabilidades.registrarComChave(chave, hash, UUID.randomUUID(), agora,
                    agora.plusMillis(atrasoConfirmacao), resultadoPortabilidade);
            if (gravada && perderPrimeiraResposta) {
                return ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT).build();
            }
            registro = portabilidades.consultarRegistro(chave);
        }
        var aceita = registro.orElseThrow();
        if (!aceita.hash().equals(hash)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A chave já foi usada para outra solicitação.");
        }
        byte[] recibo = json.writeValueAsBytes(new Recibo(aceita.protocolo()));
        return ResponseEntity.accepted().contentType(MediaType.APPLICATION_JSON)
                .header(PortabilidadeContrato.ASSINATURA, hmac.assinar(PortabilidadeContrato.ACEITE, chave, recibo))
                .body(recibo);
    }

    @GetMapping("/operacoes-portabilidade/{protocolo}")
    public ResponseEntity<byte[]> consultarPortabilidade(@PathVariable("protocolo") UUID protocolo,
            @RequestHeader(value = PortabilidadeContrato.ASSINATURA, required = false) String assinatura) {
        if (!hmac.verificar(PortabilidadeContrato.CONSULTA, protocolo, new byte[0], assinatura)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Assinatura inválida.");
        }
        Status status = portabilidades.consultarStatus(protocolo, Instant.now())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Protocolo desconhecido."));
        String motivo = status == Status.REJEITADA ? "Rejeição configurada na Central simulada." : null;
        byte[] corpo = json.writeValueAsBytes(new StatusCentral(Situacao.valueOf(status.name()), motivo));
        var resposta = ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON)
                .header(PortabilidadeContrato.ASSINATURA, hmac.assinar(PortabilidadeContrato.RESULTADO, protocolo, corpo));
        if (status == Status.PENDENTE) resposta.header("Retry-After", "2");
        return resposta.body(corpo);
    }

    @PostMapping("/autorizacoes")
    public ResponseEntity<Autorizacao> autorizar(@RequestBody SolicitacaoOptIn solicitacao) {
        String beneficiarioId = solicitacao.beneficiarioId();
        String convenioId = solicitacao.convenioId();
        buscarParcelasDemo(beneficiarioId, convenioId);

        UUID id = UUID.randomUUID();
        int inseridas = jdbc.sql("""
                INSERT INTO autorizacoes (id, beneficiario_id, convenio_id)
                VALUES (:id, :beneficiario, :convenio)
                ON CONFLICT (beneficiario_id, convenio_id) DO NOTHING
                """)
                .param("id", id.toString())
                .param("beneficiario", beneficiarioId)
                .param("convenio", convenioId)
                .update();

        UUID autorizadoId = inseridas == 1 ? id : consultaAutorizacao(beneficiarioId, convenioId);
        HttpStatus status = inseridas == 1 ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(new Autorizacao(autorizadoId, beneficiarioId, convenioId));
    }

    @GetMapping("/beneficiarios/{beneficiarioId}/agenda")
    public List<Parcela> consultarAgenda(@PathVariable("beneficiarioId") String beneficiarioId,
                                        @RequestParam("convenioId") String convenioId) {
        var parcelas = buscarParcelasDemo(beneficiarioId, convenioId);
        consultaAutorizacao(beneficiarioId, convenioId);
        LocalDate hoje = LocalDate.now();
        return parcelas.stream()
                .map(p -> new Parcela(p.id(), convenioId, p.valor(), hoje.plusDays(p.dias()), p.status()))
                .toList();
    }

    private UUID consultaAutorizacao(String beneficiarioId, String convenioId) {
        return jdbc.sql("""
                SELECT id FROM autorizacoes
                WHERE beneficiario_id = :beneficiario AND convenio_id = :convenio
                """)
                .param("beneficiario", beneficiarioId)
                .param("convenio", convenioId)
                .query(String.class)
                .optional()
                .map(UUID::fromString)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Autorização necessária."));
    }

    private List<ParcelaExemplo> buscarParcelasDemo(String beneficiarioId, String convenioId) {
        if (beneficiarioId == null || beneficiarioId.isBlank() || convenioId == null || convenioId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Informe o beneficiário e o convênio.");
        }
        var convenios = AGENDA_DEMO.get(beneficiarioId);
        if (convenios == null || !convenios.containsKey(convenioId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Beneficiário ou convênio ausente na demonstração.");
        }
        return convenios.get(convenioId);
    }

    private record ParcelaExemplo(String id, BigDecimal valor, int dias, StatusParcela status) {}
}
