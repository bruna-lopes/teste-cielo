package com.teste_cielo.backend.infra.persistencia;

import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.teste_cielo.backend.contrato.AgendaContrato.StatusParcela;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.Detalhe;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.Evento;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.PaginaOperacoes;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.Resumo;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.Situacao;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.Solicitacao;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.StatusCentral;
import com.teste_cielo.backend.dominio.FalhaAplicacao.Tipo;
import com.teste_cielo.backend.dominio.FalhaAplicacao;
import com.teste_cielo.backend.service.porta.RepositorioPortabilidade;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Profile("!central")
public class AcompanhamentoJdbcRepository implements RepositorioPortabilidade {
    private final JdbcClient jdbc;

    public AcompanhamentoJdbcRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    @Override
    public boolean registrar(UUID chave, String hash, String corpo, Solicitacao pedido, Instant prazoEnvio) {
        int criadas = jdbc.sql("""
                INSERT INTO solicitacoes_portabilidade (chave_idempotencia, hash_solicitacao, solicitacao_json,
                    proximo_envio_em, tentativas_envio, registrada_em)
                VALUES (:chave, :hash, :corpo, :prazo, 1, :agora)
                ON CONFLICT (chave_idempotencia) DO NOTHING
                """)
                .param("chave", chave.toString()).param("hash", hash).param("corpo", corpo)
                .param("prazo", prazoEnvio.toEpochMilli()).param("agora", Instant.now().toEpochMilli()).update();
        if (criadas == 0) return false;

        for (String parcela : pedido.parcelas()) {
            int reservadas = jdbc.sql("""
                    INSERT INTO parcelas_portabilidade (chave_idempotencia, beneficiario_id, convenio_id, parcela_id)
                    SELECT :chave, :beneficiario, :convenio, :parcela
                    WHERE NOT EXISTS (
                        SELECT 1 FROM parcelas_portabilidade p
                        JOIN solicitacoes_portabilidade s ON s.chave_idempotencia = p.chave_idempotencia
                        WHERE p.beneficiario_id = :beneficiario AND p.convenio_id = :convenio
                          AND p.parcela_id = :parcela AND s.status <> 'REJEITADA'
                    )
                    """)
                    .param("chave", chave.toString()).param("beneficiario", pedido.beneficiarioId())
                    .param("convenio", pedido.convenioId()).param("parcela", parcela).update();
            if (reservadas == 0) {
                throw new FalhaAplicacao(Tipo.CONFLITO, "Parcela já vinculada a outra portabilidade.");
            }
        }
        evento(chave, "SOLICITADA", "Solicitação registrada no backend.");
        return true;
    }

    @Override
    public Optional<Registro> consultarRegistro(UUID chave) {
        return jdbc.sql("""
                SELECT hash_solicitacao, protocolo, status, json_extract(solicitacao_json, '$.beneficiarioId') beneficiario
                FROM solicitacoes_portabilidade WHERE chave_idempotencia = :chave
                """)
                .param("chave", chave.toString())
                .query((rs, row) -> new Registro(rs.getString("hash_solicitacao"), rs.getString("protocolo"),
                        rs.getString("status"), rs.getString("beneficiario")))
                .optional();
    }

    @Override
    public List<Envio> enviosPendentes(Instant agora, Instant enviosVencidosAte) {
        return jdbc.sql("""
                SELECT chave_idempotencia, solicitacao_json, tentativas_envio, registrada_em, status
                FROM solicitacoes_portabilidade
                WHERE (protocolo IS NULL AND status = 'ENVIANDO' AND registrada_em <= :vencidos)
                   OR (protocolo IS NULL AND status IN ('ENVIANDO', 'EM_RECONCILIACAO') AND proximo_envio_em <= :agora)
                ORDER BY (status = 'ENVIANDO' AND registrada_em <= :vencidos) DESC, proximo_envio_em LIMIT 25
                """)
                .param("agora", agora.toEpochMilli()).param("vencidos", enviosVencidosAte.toEpochMilli())
                .query((rs, row) -> new Envio(UUID.fromString(rs.getString("chave_idempotencia")),
                        rs.getString("solicitacao_json"), rs.getInt("tentativas_envio"),
                        Instant.ofEpochMilli(rs.getLong("registrada_em")), "EM_RECONCILIACAO".equals(rs.getString("status"))))
                .list();
    }

    @Override
    public boolean reservarEnvio(Envio envio, Instant agora, Instant prazo) {
        return jdbc.sql("""
                UPDATE solicitacoes_portabilidade SET proximo_envio_em = :prazo, tentativas_envio = :tentativa
                WHERE chave_idempotencia = :chave AND protocolo IS NULL AND status = :status
                  AND tentativas_envio = :anterior AND proximo_envio_em <= :agora
                """)
                .param("prazo", prazo.toEpochMilli()).param("tentativa", envio.tentativas() + 1)
                .param("chave", envio.chave().toString()).param("anterior", envio.tentativas())
                .param("status", envio.emReconciliacao() ? "EM_RECONCILIACAO" : "ENVIANDO")
                .param("agora", agora.toEpochMilli()).update() == 1;
    }

    @Transactional
    @Override
    public void reconciliarEnvio(UUID chave, Instant proxima) {
        int alteradas = jdbc.sql("""
                UPDATE solicitacoes_portabilidade SET status = 'EM_RECONCILIACAO',
                    proximo_envio_em = MAX(COALESCE(proximo_envio_em, 0), :proxima)
                WHERE chave_idempotencia = :chave AND protocolo IS NULL AND status = 'ENVIANDO'
                """)
                .param("chave", chave.toString()).param("proxima", proxima.toEpochMilli()).update();
        if (alteradas == 1) {
            evento(chave, "EM_RECONCILIACAO",
                    "Prazo para receber o protocolo encerrado. A recuperação segue com a mesma chave e as parcelas reservadas.");
        }
    }

    @Transactional
    @Override
    public void aceitar(UUID chave, UUID protocolo) {
        int alteradas = jdbc.sql("""
                UPDATE solicitacoes_portabilidade SET protocolo = :protocolo, status = 'PENDENTE',
                    proxima_consulta_em = :agora, protocolo_recebido_em = :agora, tentativas = 0, proximo_envio_em = NULL
                WHERE chave_idempotencia = :chave AND protocolo IS NULL AND status IN ('ENVIANDO', 'EM_RECONCILIACAO')
                """)
                .param("chave", chave.toString()).param("protocolo", protocolo.toString())
                .param("agora", Instant.now().toEpochMilli()).update();
        if (alteradas == 1) evento(chave, "PROTOCOLO_RECEBIDO", "A Central aceitou o envio (HTTP 202).");
    }

    @Transactional
    @Override
    public void falhaEnvio(UUID chave, int tentativa, int codigo, Instant proxima, String motivo, boolean emReconciliacao) {
        int alteradas = jdbc.sql("""
                UPDATE solicitacoes_portabilidade
                SET status = CASE WHEN :motivo IS NULL THEN status ELSE 'REJEITADA' END,
                    proximo_envio_em = :proxima, motivo_rejeicao = :motivo
                WHERE chave_idempotencia = :chave AND protocolo IS NULL AND tentativas_envio = :tentativa
                  AND status IN ('ENVIANDO', 'EM_RECONCILIACAO') AND (status = :statusDaTentativa OR :motivo IS NOT NULL)
                """)
                .param("chave", chave.toString()).param("tentativa", tentativa)
                .param("statusDaTentativa", emReconciliacao ? "EM_RECONCILIACAO" : "ENVIANDO")
                .param("proxima", proxima == null ? null : proxima.toEpochMilli(), java.sql.Types.BIGINT)
                .param("motivo", motivo, java.sql.Types.VARCHAR)
                .update();
        if (alteradas == 1) {
            if (motivo != null) {
                evento(chave, "REJEITADA", motivo);
            } else if (!emReconciliacao) {
                evento(chave, "FALHA_NO_ENVIO", "Envio sem recibo confirmado (HTTP " + codigo + "). Nova tentativa agendada.");
            }
        }
    }

    @Override
    public List<ConsultaPendente> pendentes(Instant agora, Instant protocolosVencidosAte) {
        return jdbc.sql("""
                SELECT chave_idempotencia, protocolo, solicitacao_json, tentativas, proxima_consulta_em,
                    protocolo_recebido_em, status
                FROM solicitacoes_portabilidade WHERE status IN ('PENDENTE', 'EM_RECONCILIACAO')
                  AND protocolo IS NOT NULL
                  AND (proxima_consulta_em <= :agora OR (status = 'PENDENTE' AND protocolo_recebido_em <= :vencidos))
                ORDER BY (status = 'PENDENTE' AND protocolo_recebido_em <= :vencidos) DESC, proxima_consulta_em
                LIMIT 25
                """)
                .param("agora", agora.toEpochMilli())
                .param("vencidos", protocolosVencidosAte.toEpochMilli())
                .query((rs, row) -> new ConsultaPendente(UUID.fromString(rs.getString("chave_idempotencia")),
                        UUID.fromString(rs.getString("protocolo")), rs.getString("solicitacao_json"),
                        rs.getInt("tentativas"), rs.getLong("proxima_consulta_em"),
                        Instant.ofEpochMilli(rs.getLong("protocolo_recebido_em")),
                        "EM_RECONCILIACAO".equals(rs.getString("status"))))
                .list();
    }

    @Transactional
    @Override
    public void encaminharParaReconciliacao(ConsultaPendente operacao, Instant proxima) {
        int alteradas = jdbc.sql("""
                UPDATE solicitacoes_portabilidade SET status = 'EM_RECONCILIACAO',
                    proxima_consulta_em = MAX(proxima_consulta_em, :proxima)
                WHERE chave_idempotencia = :chave AND status = 'PENDENTE'
                """)
                .param("chave", operacao.chave().toString()).param("proxima", proxima.toEpochMilli()).update();
        if (alteradas == 1) {
            evento(operacao.chave(), "EM_RECONCILIACAO",
                    "Prazo de acompanhamento encerrado. As parcelas seguem reservadas até o resultado da Central.");
        }
    }

    @Transactional
    @Override
    public void reagendar(ConsultaPendente operacao, Instant proxima, String falha) {
        int alteradas = jdbc.sql("""
                UPDATE solicitacoes_portabilidade SET proxima_consulta_em = :proxima, tentativas = tentativas + 1
                WHERE chave_idempotencia = :chave AND status = :status AND tentativas = :versao
                  AND proxima_consulta_em = :anterior
                """)
                .param("chave", operacao.chave().toString()).param("proxima", proxima.toEpochMilli())
                .param("status", operacao.emReconciliacao() ? "EM_RECONCILIACAO" : "PENDENTE")
                .param("versao", operacao.tentativas()).param("anterior", operacao.proximaConsultaEm()).update();
        if (alteradas == 1 && falha != null) evento(operacao.chave(), "FALHA_NA_CONSULTA", falha);
    }

    @Transactional
    @Override
    public void finalizar(ConsultaPendente operacao, StatusCentral retorno, Solicitacao pedido) {
        int alteradas = jdbc.sql("""
                UPDATE solicitacoes_portabilidade
                SET status = :status, motivo_rejeicao = :motivo, proxima_consulta_em = NULL
                WHERE chave_idempotencia = :chave AND status IN ('PENDENTE', 'EM_RECONCILIACAO')
                """)
                .param("chave", operacao.chave().toString()).param("status", retorno.status().name())
                .param("motivo", retorno.motivoRejeicao(), java.sql.Types.VARCHAR).update();
        if (alteradas == 0) return;

        if (retorno.status() == Situacao.CONFIRMADA) {
            var conta = pedido.contaRecebimento();
            int atualizadas = jdbc.sql("""
                    UPDATE parcelas_portabilidade SET banco = :banco, agencia = :agencia, conta = :conta
                    WHERE chave_idempotencia = :chave
                    """)
                    .param("chave", operacao.chave().toString()).param("banco", conta.banco())
                    .param("agencia", conta.agencia()).param("conta", conta.conta()).update();
            if (atualizadas != pedido.parcelas().size()) {
                throw new IllegalStateException("O número de parcelas atualizadas diverge da solicitação.");
            }
            evento(operacao.chave(), "CONFIRMADA", "A Central confirmou a operação.");
            evento(operacao.chave(), "CONTA_ATUALIZADA", "Conta de recebimento atualizada nas parcelas selecionadas.");
        } else {
            evento(operacao.chave(), "REJEITADA", retorno.motivoRejeicao());
        }
    }

    @Override
    public Map<String, StatusParcela> situacoesDasParcelas(String beneficiario, String convenio) {
        return jdbc.sql("""
                SELECT p.parcela_id, MAX(p.conta IS NOT NULL) confirmada
                FROM parcelas_portabilidade p
                JOIN solicitacoes_portabilidade s ON s.chave_idempotencia = p.chave_idempotencia
                WHERE p.beneficiario_id = :beneficiario AND p.convenio_id = :convenio
                  AND s.status <> 'REJEITADA'
                GROUP BY p.parcela_id
                """)
                .param("beneficiario", beneficiario).param("convenio", convenio)
                .query(rs -> {
                    Map<String, StatusParcela> situacoes = new HashMap<>();
                    while (rs.next()) {
                        situacoes.put(rs.getString("parcela_id"), rs.getBoolean("confirmada")
                                ? StatusParcela.PORTADA : StatusParcela.EM_PORTABILIDADE);
                    }
                    return situacoes;
                });
    }

    @Transactional(readOnly = true)
    @Override
    public PaginaOperacoes listar(String beneficiario, String convenio, long cursor, int limite) {
        record Recorte(List<Resumo> operacoes, String proximoCursor) {}
        var pagina = jdbc.sql("""
                SELECT rowid, chave_idempotencia, protocolo, status, motivo_rejeicao,
                    json_extract(solicitacao_json, '$.beneficiarioId') beneficiario,
                    json_extract(solicitacao_json, '$.convenioId') convenio
                FROM solicitacoes_portabilidade
                WHERE json_extract(solicitacao_json, '$.beneficiarioId') = :beneficiario AND rowid <= :cursor
                ORDER BY rowid DESC LIMIT :limite
                """)
                .param("beneficiario", beneficiario).param("cursor", cursor).param("limite", limite + 1)
                .query(rs -> {
                    List<Resumo> operacoes = new ArrayList<>(limite);
                    while (rs.next()) {
                        if (operacoes.size() == limite) return new Recorte(operacoes, rs.getString("rowid"));
                        operacoes.add(new Resumo(UUID.fromString(rs.getString("chave_idempotencia")),
                                rs.getString("protocolo"), rs.getString("status"), rs.getString("motivo_rejeicao"),
                                rs.getString("beneficiario"), rs.getString("convenio")));
                    }
                    return new Recorte(operacoes, null);
                });

        return jdbc.sql("""
                SELECT EXISTS (
                    SELECT 1 FROM solicitacoes_portabilidade
                    WHERE json_extract(solicitacao_json, '$.beneficiarioId') = :beneficiario
                      AND status IN ('ENVIANDO', 'PENDENTE', 'EM_RECONCILIACAO')
                ) em_andamento, COALESCE((
                    SELECT versao FROM versoes_agenda_portabilidade
                    WHERE beneficiario_id = :beneficiario AND convenio_id = :convenio
                ), 0) versao_agenda
                """)
                .param("beneficiario", beneficiario).param("convenio", convenio, Types.VARCHAR)
                .query((rs, row) -> new PaginaOperacoes(pagina.operacoes(), pagina.proximoCursor(),
                        rs.getBoolean("em_andamento"), rs.getLong("versao_agenda")))
                .single();
    }

    @Transactional
    @Override
    public Optional<Detalhe> detalhar(UUID chave, String beneficiario) {
        return jdbc.sql("""
                SELECT s.protocolo, s.status, s.motivo_rejeicao,
                    (SELECT banco || ' / ' || agencia || ' / final ' || substr(conta, -4)
                     FROM parcelas_portabilidade p WHERE p.chave_idempotencia = s.chave_idempotencia
                         AND conta IS NOT NULL LIMIT 1) destino
                FROM solicitacoes_portabilidade s WHERE s.chave_idempotencia = :chave
                    AND json_extract(s.solicitacao_json, '$.beneficiarioId') = :beneficiario
                """)
                .param("chave", chave.toString()).param("beneficiario", beneficiario)
                .query((rs, row) -> new Detalhe(chave, rs.getString("protocolo"), rs.getString("status"),
                        rs.getString("motivo_rejeicao"), rs.getString("destino"), List.of()))
                .optional()
                .map(detalhe -> new Detalhe(detalhe.id(), detalhe.protocolo(), detalhe.status(),
                        detalhe.motivoRejeicao(), detalhe.contaAtualizada(), eventos(chave)));
    }

    private List<Evento> eventos(UUID chave) {
        return jdbc.sql("""
                SELECT id, ocorrido_em, tipo, detalhe FROM eventos_portabilidade
                WHERE chave_idempotencia = :chave ORDER BY id
                """)
                .param("chave", chave.toString())
                .query((rs, row) -> new Evento(rs.getLong("id"), Instant.ofEpochMilli(rs.getLong("ocorrido_em")),
                        rs.getString("tipo"), rs.getString("detalhe")))
                .list();
    }

    private void evento(UUID chave, String tipo, String detalhe) {
        jdbc.sql("""
                INSERT INTO eventos_portabilidade (chave_idempotencia, ocorrido_em, tipo, detalhe)
                VALUES (:chave, :agora, :tipo, :detalhe)
                """)
                .param("chave", chave.toString()).param("agora", Instant.now().toEpochMilli())
                .param("tipo", tipo).param("detalhe", detalhe).update();
    }
}
