package com.teste_cielo.backend.infra.persistencia;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.teste_cielo.backend.contrato.PortabilidadeContrato.Situacao;
import com.teste_cielo.backend.service.porta.RepositorioCentralSimulada;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class CentralSimuladaJdbcRepository implements RepositorioCentralSimulada {
    private final JdbcClient jdbc;

    public CentralSimuladaJdbcRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void registrar(UUID protocolo, Instant criadaEm, Instant conclusaoPrevistaEm, Situacao statusFinal) {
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

    @Override
    public Optional<Registro> consultarRegistro(UUID chave) {
        return jdbc.sql("""
                SELECT protocolo, hash_solicitacao FROM portabilidades WHERE chave_idempotencia = :chave
                """)
                .param("chave", chave.toString())
                .query((row, index) -> new Registro(UUID.fromString(row.getString("protocolo")), row.getString("hash_solicitacao")))
                .optional();
    }

    @Override
    public boolean registrarComChave(UUID chave, String hash, UUID protocolo, Instant criadaEm, Instant conclusaoPrevistaEm,
                              Situacao statusFinal) {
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


    @Override
    public Optional<Situacao> consultarStatus(UUID protocolo, Instant agora) {
        return jdbc.sql("""
                SELECT conclusao_prevista_em, status_final
                FROM portabilidades
                WHERE protocolo = :protocolo
                """)
                .param("protocolo", protocolo.toString())
                .query((row, index) -> {
                    Instant conclusao = Instant.ofEpochMilli(row.getLong("conclusao_prevista_em"));
                    return agora.isBefore(conclusao) ? Situacao.PENDENTE : Situacao.valueOf(row.getString("status_final"));
                })
                .optional();
    }

    @Override
    public boolean registrarAutorizacao(UUID id, String beneficiario, String convenio) {
        return jdbc.sql("""
                INSERT INTO autorizacoes (id, beneficiario_id, convenio_id)
                VALUES (:id, :beneficiario, :convenio)
                ON CONFLICT (beneficiario_id, convenio_id) DO NOTHING
                """)
                .param("id", id.toString())
                .param("beneficiario", beneficiario)
                .param("convenio", convenio)
                .update() == 1;
    }

    @Override
    public Optional<UUID> consultarAutorizacao(String beneficiario, String convenio) {
        return jdbc.sql("""
                SELECT id FROM autorizacoes
                WHERE beneficiario_id = :beneficiario AND convenio_id = :convenio
                """)
                .param("beneficiario", beneficiario)
                .param("convenio", convenio)
                .query(String.class)
                .optional()
                .map(UUID::fromString);
    }
}
