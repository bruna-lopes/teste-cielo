package com.teste_cielo.backend.contrato;

import java.util.UUID;

import com.teste_cielo.backend.contrato.PortabilidadeContrato.Situacao;

public final class DiagnosticoCentralContrato {
    private DiagnosticoCentralContrato() {}

    public enum Falha { NENHUMA, TIMEOUT, REJEICAO }

    public record Resultado(UUID protocolo, Situacao status) {}
}
