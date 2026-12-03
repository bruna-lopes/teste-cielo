package com.teste_cielo.backend.service.porta;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.teste_cielo.backend.contrato.PortabilidadeContrato.Situacao;

public interface RepositorioCentralSimulada {
    boolean registrarAutorizacao(UUID id, String beneficiario, String convenio);

    Optional<UUID> consultarAutorizacao(String beneficiario, String convenio);

    void registrar(UUID protocolo, Instant criadaEm, Instant conclusaoPrevistaEm, Situacao statusFinal);

    Optional<Registro> consultarRegistro(UUID chave);

    boolean registrarComChave(UUID chave, String hash, UUID protocolo, Instant criadaEm,
                              Instant conclusaoPrevistaEm, Situacao statusFinal);

    Optional<Situacao> consultarStatus(UUID protocolo, Instant agora);

    record Registro(UUID protocolo, String hash) {}
}
