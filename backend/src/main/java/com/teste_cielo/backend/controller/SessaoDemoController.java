package com.teste_cielo.backend.controller;

import com.teste_cielo.backend.contrato.SessaoContrato.SessaoDemo;
import com.teste_cielo.backend.contrato.SessaoContrato;
import com.teste_cielo.backend.service.SessaoDemoService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;

import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("demo & !central")
class SessaoDemoController {
    private final SessaoDemoService sessoes;

    SessaoDemoController(SessaoDemoService sessoes) {
        this.sessoes = sessoes;
    }

    @Operation(summary = "Obter o token de um beneficiário de demonstração")
    @SecurityRequirements
    @GetMapping(SessaoContrato.CAMINHO_DEMO)
    SessaoDemo consultar(@PathVariable String beneficiario) {
        return sessoes.consultar(beneficiario);
    }
}
