package com.teste_cielo.backend.service;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.teste_cielo.backend.contrato.PortabilidadeContrato.Detalhe;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.Recibo;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.Resumo;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.Solicitacao;
import com.teste_cielo.backend.dominio.FalhaAplicacao.Tipo;
import com.teste_cielo.backend.dominio.FalhaAplicacao;
import com.teste_cielo.backend.dominio.RegrasPortabilidade;
import com.teste_cielo.backend.service.porta.CentralConvenios;
import com.teste_cielo.backend.service.porta.RepositorioPortabilidade.Envio;
import com.teste_cielo.backend.service.porta.RepositorioPortabilidade;
import com.teste_cielo.backend.service.porta.SerializadorSolicitacao;

public class PortabilidadeService {
    private static final Duration PRAZO_ENVIO = Duration.ofSeconds(15);

    private final RepositorioPortabilidade dados;
    private final CentralConvenios central;
    private final SerializadorSolicitacao serializador;

    public PortabilidadeService(RepositorioPortabilidade dados, CentralConvenios central, SerializadorSolicitacao serializador) {
        this.dados = dados;
        this.central = central;
        this.serializador = serializador;
    }

    public Recibo registrar(UUID chave, Solicitacao solicitacao, String beneficiario) {
        Solicitacao pedido = RegrasPortabilidade.normalizar(solicitacao);
        if (!beneficiario.equals(pedido.beneficiarioId())) {
            throw new FalhaAplicacao(Tipo.ACESSO_NEGADO, "Beneficiário fora do escopo do usuário.");
        }

        byte[] corpo = serializador.serializar(pedido);
        String hash = RegrasPortabilidade.hash(corpo);
        var registro = dados.consultarRegistro(chave);
        if (registro.isEmpty()) {
            RegrasPortabilidade.exigirParcelasElegiveis(
                    central.consultarAgenda(beneficiario, pedido.convenioId()), pedido);
            if (dados.registrar(chave, hash, new String(corpo, StandardCharsets.UTF_8), pedido,
                    Instant.now().plus(PRAZO_ENVIO))) {
                return enviar(chave, corpo, 1);
            }
            registro = dados.consultarRegistro(chave);
        }
        var operacao = registro.orElseThrow();
        if (!beneficiario.equals(operacao.beneficiario())) {
            throw new FalhaAplicacao(Tipo.NAO_ENCONTRADO, "Operação desconhecida.");
        }
        if (!hash.equals(operacao.hash())) {
            throw new FalhaAplicacao(Tipo.CONFLITO, "A chave já foi usada para outra solicitação.");
        }
        if (operacao.protocolo() != null) {
            return new Recibo(UUID.fromString(operacao.protocolo()));
        }
        if ("REJEITADA".equals(operacao.status())) {
            throw new FalhaAplicacao(Tipo.CONFLITO, "A solicitação foi rejeitada. Consulte o histórico.");
        }
        throw new FalhaAplicacao(Tipo.CENTRAL_INDISPONIVEL, "Envio em recuperação. Consulte o histórico.");
    }

    void recuperar(Envio envio) {
        Instant agora = Instant.now();
        if (dados.reservarEnvio(envio, agora, agora.plus(PRAZO_ENVIO))) {
            try {
                enviar(envio.chave(), envio.corpo().getBytes(StandardCharsets.UTF_8), envio.tentativas() + 1);
            } catch (FalhaAplicacao falhaDaCentral) {
                // O resultado da tentativa já foi persistido em enviar.
            }
        }
    }

    private Recibo enviar(UUID chave, byte[] corpo, int tentativa) {
        Recibo recibo;
        try {
            recibo = central.enviar(chave, corpo);
        } catch (FalhaAplicacao e) {
            int codigo = e.codigoIntegracao();
            if (rejeicaoDefinitiva(e.tipo())) {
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

    private boolean rejeicaoDefinitiva(Tipo tipo) {
        return switch (tipo) {
            case REQUISICAO_INVALIDA, ACESSO_NEGADO, NAO_ENCONTRADO, CONFLITO, PARCELA_INELEGIVEL -> true;
            default -> false;
        };
    }

    public List<Resumo> listar(String beneficiario) {
        return dados.listar(beneficiario);
    }

    public Detalhe detalhar(UUID chave, String beneficiario) {
        return dados.detalhar(chave, beneficiario)
                .orElseThrow(() -> new FalhaAplicacao(Tipo.NAO_ENCONTRADO, "Operação desconhecida."));
    }
}
