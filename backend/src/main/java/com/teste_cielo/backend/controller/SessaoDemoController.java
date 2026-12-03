package com.teste_cielo.backend.controller;

import com.teste_cielo.backend.contrato.SessaoContrato.SessaoDemo;
import com.teste_cielo.backend.contrato.SessaoContrato;
import com.teste_cielo.backend.service.SessaoDemoService;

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

    @GetMapping(SessaoContrato.CAMINHO_DEMO)
    SessaoDemo consultar(@PathVariable String beneficiario) {
        return sessoes.consultar(beneficiario);
    }
}
