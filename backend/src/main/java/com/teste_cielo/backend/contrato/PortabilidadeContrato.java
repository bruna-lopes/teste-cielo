package com.teste_cielo.backend.contrato;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class PortabilidadeContrato {
    private PortabilidadeContrato() {}

    public record ContaRecebimento(String banco, String agencia, String conta) {}

    public record Solicitacao(String beneficiarioId, String convenioId, List<String> parcelas,
                              String credorCessionario, ContaRecebimento contaRecebimento) {}

    public record Recibo(UUID protocolo, String status) {
        public Recibo(UUID protocolo) {
            this(protocolo, "PENDENTE");
        }
    }

    public enum Situacao { PENDENTE, CONFIRMADA, REJEITADA }

    public record Resumo(UUID id, String protocolo, String status, String motivoRejeicao,
                         String beneficiarioId, String convenioId) {}

    public record PaginaOperacoes(List<Resumo> operacoes, String proximoCursor, boolean emAndamento, long versaoAgenda) {}

    public record Evento(long id, Instant ocorridoEm, String tipo, String detalhe) {}

    public record Detalhe(UUID id, String protocolo, String status, String motivoRejeicao, String contaAtualizada,
                          List<Evento> eventos) {}

    public record StatusCentral(Situacao status, String motivoRejeicao) {}
}
