package com.teste_cielo.backend.controller;

import java.security.Principal;

import com.teste_cielo.backend.contrato.SessaoContrato.Sessao;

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
}
