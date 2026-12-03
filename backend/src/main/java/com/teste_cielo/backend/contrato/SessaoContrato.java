package com.teste_cielo.backend.contrato;

public final class SessaoContrato {
    public static final String CAMINHO_DEMO = "/api/demo/sessao/{beneficiario}";

    private SessaoContrato() {}

    public record Sessao(String beneficiarioId) {}

    public record SessaoDemo(String beneficiarioId, String token) {}
}
