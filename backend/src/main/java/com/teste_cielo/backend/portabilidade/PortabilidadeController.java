package com.teste_cielo.backend.portabilidade;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.teste_cielo.backend.central.CentralHttpClient;
import com.teste_cielo.backend.portabilidade.PortabilidadeContrato.Recibo;
import com.teste_cielo.backend.portabilidade.PortabilidadeContrato.Solicitacao;
import org.springframework.context.annotation.Profile;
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
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@RestController
@RequestMapping("/api/portabilidades")
@Profile("!central")
public class PortabilidadeController {
    private final CentralHttpClient central;
    private final AssinaturaCentral hmac;
    private final ObjectMapper json;
    private final JdbcClient jdbc;
    private final AcompanhamentoRepository acompanhamento;

    public PortabilidadeController(CentralHttpClient central, AssinaturaCentral hmac, ObjectMapper json, JdbcClient jdbc,
                                    AcompanhamentoRepository acompanhamento) {
        this.central = central;
        this.hmac = hmac;
        this.json = json;
        this.jdbc = jdbc;
        this.acompanhamento = acompanhamento;
    }

    @PostMapping
    public ResponseEntity<Recibo> registrar(@RequestHeader(PortabilidadeContrato.IDEMPOTENCIA) UUID chave,
                                             @RequestBody Solicitacao solicitacao) {
        Solicitacao pedido = PortabilidadeContrato.normalizar(solicitacao);
        byte[] corpo = json.writeValueAsBytes(pedido);
        String hash = AssinaturaCentral.hash(corpo);
        Optional<Registro> encontrado = consultar(chave);
        if (encontrado.isEmpty()) {
            PortabilidadeContrato.exigirParcelasElegiveis(
                    central.consultarAgenda(pedido.beneficiarioId(), pedido.convenioId()).getBody(), pedido);
            acompanhamento.registrar(chave, hash, new String(corpo, StandardCharsets.UTF_8), pedido);
            encontrado = consultar(chave);
        }
        Registro local = encontrado.orElseThrow();
        if (!local.hash().equals(hash)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A chave já foi usada para outra solicitação.");
        }
        if (local.protocolo() != null) {
            return ResponseEntity.accepted().body(new Recibo(UUID.fromString(local.protocolo())));
        }

        Recibo recibo;
        try {
            recibo = enviar(chave, corpo);
        } catch (ResponseStatusException e) {
            acompanhamento.falhaEnvio(chave, e.getStatusCode().value());
            throw e;
        }
        acompanhamento.aceitar(chave, recibo.protocolo());
        return ResponseEntity.accepted().body(recibo);
    }

    @GetMapping
    public List<AcompanhamentoRepository.Resumo> listar() {
        return acompanhamento.listar();
    }

    @GetMapping("/{id}")
    public AcompanhamentoRepository.Detalhe detalhar(@PathVariable("id") UUID id) {
        return acompanhamento.detalhar(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Operação desconhecida."));
    }

    private Optional<Registro> consultar(UUID chave) {
        return jdbc.sql("""
                SELECT hash_solicitacao, protocolo FROM solicitacoes_portabilidade WHERE chave_idempotencia = :chave
                """)
                .param("chave", chave.toString())
                .query((row, index) -> new Registro(row.getString("hash_solicitacao"), row.getString("protocolo")))
                .optional();
    }

    private Recibo enviar(UUID chave, byte[] corpo) {
        var resposta = central.chamar(http -> http.post().uri("/mock/central-convenios/operacoes-portabilidade")
                .contentType(MediaType.APPLICATION_JSON)
                .header(PortabilidadeContrato.IDEMPOTENCIA, chave.toString())
                .header(PortabilidadeContrato.ASSINATURA, hmac.assinar(PortabilidadeContrato.ENVIO, chave, corpo))
                .body(corpo).retrieve().toEntity(byte[].class));
        byte[] recibo = resposta.getBody();
        if (resposta.getStatusCode().value() != 202
                || !hmac.verificar(PortabilidadeContrato.ACEITE, chave, recibo,
                resposta.getHeaders().getFirst(PortabilidadeContrato.ASSINATURA))) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Recibo da Central sem assinatura válida.");
        }
        try {
            Recibo aceito = json.readValue(recibo, Recibo.class);
            if (aceito == null || aceito.protocolo() == null || !"PENDENTE".equals(aceito.status())) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Recibo inválido.");
            }
            return aceito;
        } catch (JacksonException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Recibo inválido.", e);
        }
    }

    private record Registro(String hash, String protocolo) {}
}
