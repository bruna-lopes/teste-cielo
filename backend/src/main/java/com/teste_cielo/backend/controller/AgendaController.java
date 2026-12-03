package com.teste_cielo.backend.controller;

import java.security.Principal;
import java.util.List;

import com.teste_cielo.backend.contrato.AgendaContrato.Autorizacao;
import com.teste_cielo.backend.contrato.AgendaContrato.Parcela;
import com.teste_cielo.backend.contrato.AgendaContrato.SolicitacaoOptIn;
import com.teste_cielo.backend.service.AgendaService;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@Profile("!central")
public class AgendaController {
    private final AgendaService agenda;

    public AgendaController(AgendaService agenda) {
        this.agenda = agenda;
    }

    @PostMapping("/autorizacoes")
    public ResponseEntity<Autorizacao> autorizar(@RequestBody SolicitacaoOptIn solicitacao, Principal usuario) {
        var resultado = agenda.autorizar(solicitacao, usuario.getName());
        return ResponseEntity.status(resultado.criada() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(resultado.autorizacao());
    }

    @GetMapping("/beneficiarios/{beneficiarioId}/agenda")
    public ResponseEntity<List<Parcela>> consultarAgenda(@PathVariable("beneficiarioId") String beneficiarioId,
                                                        @RequestParam("convenioId") String convenioId, Principal usuario) {
        return ResponseEntity.ok(agenda.consultar(beneficiarioId, convenioId, usuario.getName()));
    }
}
