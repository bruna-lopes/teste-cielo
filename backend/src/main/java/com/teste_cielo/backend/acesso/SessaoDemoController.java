package com.teste_cielo.backend.acesso;

import java.util.Map;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@Profile("demo & !central")
class SessaoDemoController {
    static final String CAMINHO = "/api/demo/sessao/{beneficiario}";

    private final Map<String, String> tokens = Map.of(
            "BEN-001", UUID.randomUUID().toString(),
            "BEN-002", UUID.randomUUID().toString());

    @GetMapping(CAMINHO)
    Sessao consultar(@PathVariable String beneficiario) {
        String token = tokens.get(beneficiario);
        if (token == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Beneficiário fora da demonstração.");
        }
        return new Sessao(beneficiario, token);
    }

    Map<String, String> tokens() {
        return tokens;
    }

    record Sessao(String beneficiarioId, String token) {}
}
