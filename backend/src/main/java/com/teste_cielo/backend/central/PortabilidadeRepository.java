package com.teste_cielo.backend.central;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.teste_cielo.backend.central.CentralConveniosMockController.Status;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class PortabilidadeRepository {
    private final JdbcClient jdbc;

    public PortabilidadeRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    void registrar(UUID protocolo, Instant criadaEm, Instant conclusaoPrevistaEm, Status statusFinal) {
        jdbc.sql("""
                INSERT INTO portabilidades (protocolo, criada_em, conclusao_prevista_em, status_final)
                VALUES (:protocolo, :criadaEm, :conclusaoPrevistaEm, :statusFinal)
                """)
                .param("protocolo", protocolo.toString())
                .param("criadaEm", criadaEm.toEpochMilli())
                .param("conclusaoPrevistaEm", conclusaoPrevistaEm.toEpochMilli())
                .param("statusFinal", statusFinal.name())
                .update();
    }

    Optional<Registro> consultarRegistro(UUID chave) {
        return jdbc.sql("""
                SELECT protocolo, hash_solicitacao FROM portabilidades WHERE chave_idempotencia = :chave
                """)
                .param("chave", chave.toString())
                .query((row, index) -> new Registro(UUID.fromString(row.getString("protocolo")), row.getString("hash_solicitacao")))
                .optional();
    }

    boolean registrarComChave(UUID chave, String hash, UUID protocolo, Instant criadaEm, Instant conclusaoPrevistaEm,
                              Status statusFinal) {
        return jdbc.sql("""
                INSERT INTO portabilidades (protocolo, criada_em, conclusao_prevista_em, status_final,
                                            chave_idempotencia, hash_solicitacao)
                VALUES (:protocolo, :criada, :conclusao, :statusFinal, :chave, :hash)
                ON CONFLICT (chave_idempotencia) DO NOTHING
                """)
                .param("protocolo", protocolo.toString())
                .param("criada", criadaEm.toEpochMilli())
                .param("conclusao", conclusaoPrevistaEm.toEpochMilli())
                .param("statusFinal", statusFinal.name())
                .param("chave", chave.toString())
                .param("hash", hash)
                .update() == 1;
    }

    record Registro(UUID protocolo, String hash) {}

    Optional<Status> consultarStatus(UUID protocolo, Instant agora) {
        return jdbc.sql("""
                SELECT conclusao_prevista_em, status_final
                FROM portabilidades
                WHERE protocolo = :protocolo
                """)
                .param("protocolo", protocolo.toString())
                .query((row, index) -> {
                    Instant conclusao = Instant.ofEpochMilli(row.getLong("conclusao_prevista_em"));
                    return agora.isBefore(conclusao) ? Status.PENDENTE : Status.valueOf(row.getString("status_final"));
                })
                .optional();
    }
}
