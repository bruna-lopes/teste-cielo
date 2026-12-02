package com.teste_cielo.backend.portabilidade;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.teste_cielo.backend.central.CentralHttpClient;
import com.teste_cielo.backend.portabilidade.AcompanhamentoRepository.Detalhe;
import com.teste_cielo.backend.portabilidade.AcompanhamentoRepository.Envio;
import com.teste_cielo.backend.portabilidade.AcompanhamentoRepository.Resumo;
import com.teste_cielo.backend.portabilidade.PortabilidadeContrato.Recibo;
import com.teste_cielo.backend.portabilidade.PortabilidadeContrato.Solicitacao;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

@Service
@Profile("!central")
public class PortabilidadeService {
    private static final Duration PRAZO_ENVIO = Duration.ofSeconds(15);

    private final AcompanhamentoRepository dados;
    private final CentralHttpClient central;
    private final ObjectMapper json;

    public PortabilidadeService(AcompanhamentoRepository dados, CentralHttpClient central, ObjectMapper json) {
        this.dados = dados;
        this.central = central;
        this.json = json;
    }

    public Recibo registrar(UUID chave, Solicitacao solicitacao, String beneficiario) {
        Solicitacao pedido = PortabilidadeContrato.normalizar(solicitacao);
        if (!beneficiario.equals(pedido.beneficiarioId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Beneficiário fora do escopo do usuário.");
        }

        byte[] corpo = json.writeValueAsBytes(pedido);
        String hash = AssinaturaCentral.hash(corpo);
        var registro = dados.consultarRegistro(chave);
        if (registro.isEmpty()) {
            PortabilidadeContrato.exigirParcelasElegiveis(
                    central.consultarAgenda(beneficiario, pedido.convenioId()).getBody(), pedido);
            if (dados.registrar(chave, hash, new String(corpo, StandardCharsets.UTF_8), pedido,
                    Instant.now().plus(PRAZO_ENVIO))) {
                return enviar(chave, corpo, 1);
            }
            registro = dados.consultarRegistro(chave);
        }
        var operacao = registro.orElseThrow();
        if (!beneficiario.equals(operacao.beneficiario())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Operação desconhecida.");
        }
        if (!hash.equals(operacao.hash())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A chave já foi usada para outra solicitação.");
        }
        if (operacao.protocolo() != null) {
            return new Recibo(UUID.fromString(operacao.protocolo()));
        }
        if ("REJEITADA".equals(operacao.status())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A solicitação foi rejeitada. Consulte o histórico.");
        }
        throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Envio em recuperação. Consulte o histórico.");
    }

    void recuperar(Envio envio) {
        Instant agora = Instant.now();
        if (dados.reservarEnvio(envio, agora, agora.plus(PRAZO_ENVIO))) {
            try {
                enviar(envio.chave(), envio.corpo().getBytes(StandardCharsets.UTF_8), envio.tentativas() + 1);
            } catch (ResponseStatusException falhaDaCentral) {
                // O resultado da tentativa já foi persistido em enviar.
            }
        }
    }

    private Recibo enviar(UUID chave, byte[] corpo, int tentativa) {
        Recibo recibo;
        try {
            recibo = central.enviar(chave, corpo);
        } catch (ResponseStatusException e) {
            int codigo = e.getStatusCode().value();
            if (codigo == 400 || codigo == 403 || codigo == 404 || codigo == 409 || codigo == 422) {
                dados.falhaEnvio(chave, tentativa, codigo, null, "A Central rejeitou o envio (HTTP " + codigo + ").");
            } else {
                long atraso = Math.min(60, 2L << Math.min(tentativa - 1, 5));
                dados.falhaEnvio(chave, tentativa, codigo, Instant.now().plusSeconds(atraso), null);
            }
            throw e;
        }
        dados.aceitar(chave, recibo.protocolo());
        return recibo;
    }

    public List<Resumo> listar(String beneficiario) {
        return dados.listar(beneficiario);
    }

    public Detalhe detalhar(UUID chave, String beneficiario) {
        return dados.detalhar(chave, beneficiario)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Operação desconhecida."));
    }
}
