package com.teste_cielo.backend.central;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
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
                .param("protocolo", protocolo)
                .param("criadaEm", criadaEm.atOffset(ZoneOffset.UTC))
                .param("conclusaoPrevistaEm", conclusaoPrevistaEm.atOffset(ZoneOffset.UTC))
                .param("statusFinal", statusFinal.name())
                .update();
    }

    Optional<Status> consultarStatus(UUID protocolo, Instant agora) {
        return jdbc.sql("""
                SELECT conclusao_prevista_em, status_final
                FROM portabilidades
                WHERE protocolo = :protocolo
                """)
                .param("protocolo", protocolo)
                .query((row, index) -> {
                    Instant conclusao = row.getObject("conclusao_prevista_em", OffsetDateTime.class).toInstant();
                    return agora.isBefore(conclusao) ? Status.PENDENTE : Status.valueOf(row.getString("status_final"));
                })
                .optional();
    }
}
