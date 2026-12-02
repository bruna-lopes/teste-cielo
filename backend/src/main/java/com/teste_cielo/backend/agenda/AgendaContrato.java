package com.teste_cielo.backend.agenda;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public final class AgendaContrato {
    private AgendaContrato() {}

    public record SolicitacaoOptIn(String beneficiarioId, String convenioId) {}

    public record Autorizacao(UUID id, String beneficiarioId, String convenioId) {}

    public record Parcela(String parcelaId, String convenioId, BigDecimal valor, LocalDate dataDesconto,
                          StatusParcela status) {}

    public enum StatusParcela { ABERTA, EM_PORTABILIDADE, PORTADA }
}
