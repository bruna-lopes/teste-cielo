package com.teste_cielo.backend.service;

import java.util.Map;
import java.util.UUID;

import com.teste_cielo.backend.contrato.SessaoContrato.SessaoDemo;
import com.teste_cielo.backend.dominio.FalhaAplicacao.Tipo;
import com.teste_cielo.backend.dominio.FalhaAplicacao;

public class SessaoDemoService {
    private final Map<String, String> tokens = Map.of(
            "BEN-001", UUID.randomUUID().toString(),
            "BEN-002", UUID.randomUUID().toString());

    public SessaoDemo consultar(String beneficiario) {
        String token = tokens.get(beneficiario);
        if (token == null) {
            throw new FalhaAplicacao(Tipo.NAO_ENCONTRADO, "Beneficiário fora da demonstração.");
        }
        return new SessaoDemo(beneficiario, token);
    }

    public Map<String, String> tokens() {
        return tokens;
    }
}
