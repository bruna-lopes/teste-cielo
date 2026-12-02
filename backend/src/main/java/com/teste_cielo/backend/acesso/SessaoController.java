package com.teste_cielo.backend.acesso;

import java.security.Principal;

import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("!central")
class SessaoController {
    @GetMapping("/api/sessao")
    Sessao consultar(Principal usuario) {
        return new Sessao(usuario.getName());
    }

    record Sessao(String beneficiarioId) {}
}
