package com.teste_cielo.backend.service.porta;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.teste_cielo.backend.contrato.AgendaContrato.StatusParcela;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.Detalhe;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.Resumo;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.Solicitacao;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.StatusCentral;

public interface RepositorioPortabilidade {
    boolean registrar(UUID chave, String hash, String corpo, Solicitacao pedido, Instant prazoEnvio);

    Optional<Registro> consultarRegistro(UUID chave);

    List<Envio> enviosPendentes(Instant agora);

    boolean reservarEnvio(Envio envio, Instant agora, Instant prazo);

    void aceitar(UUID chave, UUID protocolo);

    void falhaEnvio(UUID chave, int tentativa, int codigo, Instant proxima, String motivo);

    List<ConsultaPendente> pendentes(Instant agora);

    void reagendar(ConsultaPendente operacao, Instant proxima, String falha);

    void finalizar(ConsultaPendente operacao, StatusCentral retorno, Solicitacao pedido);

    Map<String, StatusParcela> situacoesDasParcelas(String beneficiario, String convenio);

    List<Resumo> listar(String beneficiario);

    Optional<Detalhe> detalhar(UUID chave, String beneficiario);

    record Registro(String hash, String protocolo, String status, String beneficiario) {}
    record Envio(UUID chave, String corpo, int tentativas) {}
    record ConsultaPendente(UUID chave, UUID protocolo, String solicitacao, int tentativas, long proximaConsultaEm) {}
}
