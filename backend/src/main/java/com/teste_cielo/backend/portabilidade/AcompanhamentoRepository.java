package com.teste_cielo.backend.portabilidade;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.teste_cielo.backend.agenda.AgendaContrato.StatusParcela;
import com.teste_cielo.backend.portabilidade.PortabilidadeContrato.Situacao;
import com.teste_cielo.backend.portabilidade.PortabilidadeContrato.Solicitacao;
import com.teste_cielo.backend.portabilidade.PortabilidadeContrato.StatusCentral;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Repository
@Profile("!central")
public class AcompanhamentoRepository {
    private final JdbcClient jdbc;

    public AcompanhamentoRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public void registrar(UUID chave, String hash, String corpo, Solicitacao pedido) {
        int criadas = jdbc.sql("""
                INSERT INTO solicitacoes_portabilidade (chave_idempotencia, hash_solicitacao, solicitacao_json)
                VALUES (:chave, :hash, :corpo)
                ON CONFLICT (chave_idempotencia) DO NOTHING
                """)
                .param("chave", chave.toString()).param("hash", hash).param("corpo", corpo).update();
        if (criadas == 0) return;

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
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Parcela já vinculada a outra portabilidade.");
            }
        }
        evento(chave, "SOLICITADA", "Solicitação registrada no backend.");
    }

    @Transactional
    public void aceitar(UUID chave, UUID protocolo) {
        int alteradas = jdbc.sql("""
                UPDATE solicitacoes_portabilidade SET protocolo = :protocolo, status = 'PENDENTE',
                    proxima_consulta_em = :agora
                WHERE chave_idempotencia = :chave AND protocolo IS NULL
                """)
                .param("chave", chave.toString()).param("protocolo", protocolo.toString())
                .param("agora", Instant.now().toEpochMilli()).update();
        if (alteradas == 1) evento(chave, "PROTOCOLO_RECEBIDO", "A Central aceitou o envio (HTTP 202).");
    }

    public void falhaEnvio(UUID chave, int codigo) {
        jdbc.sql("""
                INSERT INTO eventos_portabilidade (chave_idempotencia, ocorrido_em, tipo, detalhe)
                SELECT chave_idempotencia, :agora, 'FALHA_NO_ENVIO', :detalhe
                FROM solicitacoes_portabilidade WHERE chave_idempotencia = :chave AND status = 'ENVIANDO'
                """)
                .param("chave", chave.toString()).param("agora", Instant.now().toEpochMilli())
                .param("detalhe", "Envio sem recibo confirmado (HTTP " + codigo + "). Reenvie com a mesma chave.")
                .update();
    }

    public List<ConsultaPendente> pendentes(Instant agora) {
        return jdbc.sql("""
                SELECT chave_idempotencia, protocolo, solicitacao_json, tentativas, proxima_consulta_em
                FROM solicitacoes_portabilidade WHERE status = 'PENDENTE' AND proxima_consulta_em <= :agora
                ORDER BY proxima_consulta_em LIMIT 25
                """)
                .param("agora", agora.toEpochMilli())
                .query((rs, row) -> new ConsultaPendente(UUID.fromString(rs.getString("chave_idempotencia")),
                        UUID.fromString(rs.getString("protocolo")), rs.getString("solicitacao_json"),
                        rs.getInt("tentativas"), rs.getLong("proxima_consulta_em")))
                .list();
    }

    @Transactional
    public void reagendar(ConsultaPendente operacao, Instant proxima, String falha) {
        int alteradas = jdbc.sql("""
                UPDATE solicitacoes_portabilidade SET proxima_consulta_em = :proxima, tentativas = tentativas + 1
                WHERE chave_idempotencia = :chave AND status = 'PENDENTE' AND tentativas = :versao
                  AND proxima_consulta_em = :anterior
                """)
                .param("chave", operacao.chave().toString()).param("proxima", proxima.toEpochMilli())
                .param("versao", operacao.tentativas()).param("anterior", operacao.proximaConsultaEm()).update();
        if (alteradas == 1 && falha != null) evento(operacao.chave(), "FALHA_NA_CONSULTA", falha);
    }

    @Transactional
    public void finalizar(ConsultaPendente operacao, StatusCentral retorno, Solicitacao pedido) {
        int alteradas = jdbc.sql("""
                UPDATE solicitacoes_portabilidade
                SET status = :status, motivo_rejeicao = :motivo, proxima_consulta_em = NULL
                WHERE chave_idempotencia = :chave AND status = 'PENDENTE'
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

    public List<Resumo> listar() {
        return jdbc.sql("""
                SELECT chave_idempotencia, protocolo, status, motivo_rejeicao,
                    json_extract(solicitacao_json, '$.beneficiarioId') beneficiario,
                    json_extract(solicitacao_json, '$.convenioId') convenio
                FROM solicitacoes_portabilidade ORDER BY rowid DESC
                """)
                .query((rs, row) -> new Resumo(UUID.fromString(rs.getString("chave_idempotencia")),
                        rs.getString("protocolo"), rs.getString("status"), rs.getString("motivo_rejeicao"),
                        rs.getString("beneficiario"), rs.getString("convenio")))
                .list();
    }

    @Transactional
    public Optional<Detalhe> detalhar(UUID chave) {
        var eventos = jdbc.sql("""
                SELECT id, ocorrido_em, tipo, detalhe FROM eventos_portabilidade
                WHERE chave_idempotencia = :chave ORDER BY id
                """)
                .param("chave", chave.toString())
                .query((rs, row) -> new Evento(rs.getLong("id"), Instant.ofEpochMilli(rs.getLong("ocorrido_em")),
                        rs.getString("tipo"), rs.getString("detalhe")))
                .list();
        return jdbc.sql("""
                SELECT s.protocolo, s.status, s.motivo_rejeicao,
                    (SELECT banco || ' / ' || agencia || ' / final ' || substr(conta, -4)
                     FROM parcelas_portabilidade p WHERE p.chave_idempotencia = s.chave_idempotencia
                         AND conta IS NOT NULL LIMIT 1) destino
                FROM solicitacoes_portabilidade s WHERE s.chave_idempotencia = :chave
                """)
                .param("chave", chave.toString())
                .query((rs, row) -> new Detalhe(chave, rs.getString("protocolo"), rs.getString("status"),
                        rs.getString("motivo_rejeicao"), rs.getString("destino"), eventos))
                .optional();
    }

    private void evento(UUID chave, String tipo, String detalhe) {
        jdbc.sql("""
                INSERT INTO eventos_portabilidade (chave_idempotencia, ocorrido_em, tipo, detalhe)
                VALUES (:chave, :agora, :tipo, :detalhe)
                """)
                .param("chave", chave.toString()).param("agora", Instant.now().toEpochMilli())
                .param("tipo", tipo).param("detalhe", detalhe).update();
    }

    public record ConsultaPendente(UUID chave, UUID protocolo, String solicitacao, int tentativas, long proximaConsultaEm) {}
    public record Resumo(UUID id, String protocolo, String status, String motivoRejeicao, String beneficiarioId, String convenioId) {}
    public record Evento(long id, Instant ocorridoEm, String tipo, String detalhe) {}
    public record Detalhe(UUID id, String protocolo, String status, String motivoRejeicao, String contaAtualizada,
                          List<Evento> eventos) {}
}
