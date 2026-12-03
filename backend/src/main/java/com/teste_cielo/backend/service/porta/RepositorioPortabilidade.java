package com.teste_cielo.backend.service.porta;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.teste_cielo.backend.contrato.AgendaContrato.StatusParcela;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.Detalhe;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.PaginaOperacoes;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.Solicitacao;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.StatusCentral;

public interface RepositorioPortabilidade {
    boolean registrar(UUID chave, String hash, String corpo, Solicitacao pedido, Instant prazoEnvio);

    Optional<Registro> consultarRegistro(UUID chave);

    List<Envio> enviosPendentes(Instant agora, Instant enviosVencidosAte);

    boolean reservarEnvio(Envio envio, Instant agora, Instant prazo);
    void reconciliarEnvio(UUID chave, Instant proxima);

    void aceitar(UUID chave, UUID protocolo);

    void falhaEnvio(UUID chave, int tentativa, int codigo, Instant proxima, String motivo, boolean emReconciliacao);

    List<ConsultaPendente> pendentes(Instant agora, Instant protocolosVencidosAte);

    void encaminharParaReconciliacao(ConsultaPendente operacao, Instant proxima);

    void reagendar(ConsultaPendente operacao, Instant proxima, String falha);

    void finalizar(ConsultaPendente operacao, StatusCentral retorno, Solicitacao pedido);

    Map<String, StatusParcela> situacoesDasParcelas(String beneficiario, String convenio);

    PaginaOperacoes listar(String beneficiario, String convenio, long cursor, int limite);

    Optional<Detalhe> detalhar(UUID chave, String beneficiario);

    record Registro(String hash, String protocolo, String status, String beneficiario) {}
    record Envio(UUID chave, String corpo, int tentativas, Instant registradaEm, boolean emReconciliacao) {}
    record ConsultaPendente(UUID chave, UUID protocolo, String solicitacao, int tentativas, long proximaConsultaEm,
                            Instant protocoloRecebidoEm, boolean emReconciliacao) {}
}
