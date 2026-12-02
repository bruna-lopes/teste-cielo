package com.teste_cielo.backend.agenda;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public final class AgendaContrato {
    public static final String BASE_CENTRAL = "/mock/central-convenios";
    public static final String CAMINHO_AUTORIZACOES = "/autorizacoes";
    public static final String CAMINHO_AGENDA = "/beneficiarios/{beneficiarioId}/agenda";
    public static final String REQUISICAO_ID = "X-Central-Request-Id";
    public static final String OPT_IN = "POST " + BASE_CENTRAL + CAMINHO_AUTORIZACOES;
    public static final String AGENDA = "GET " + BASE_CENTRAL + CAMINHO_AGENDA;

    private AgendaContrato() {}

    public static String contextoResposta(String operacao, int status) {
        return status + " " + operacao;
    }

    public record SolicitacaoOptIn(String beneficiarioId, String convenioId) {}

    public record Autorizacao(UUID id, String beneficiarioId, String convenioId) {}

    public record Parcela(String parcelaId, String convenioId, BigDecimal valor, LocalDate dataDesconto,
                          StatusParcela status) {}

    public enum StatusParcela { ABERTA, EM_PORTABILIDADE, PORTADA }
}
