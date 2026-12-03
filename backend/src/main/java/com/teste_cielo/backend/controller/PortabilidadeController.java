package com.teste_cielo.backend.controller;

import java.security.Principal;
import java.util.UUID;

import com.teste_cielo.backend.contrato.CentralHttpContrato;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.Detalhe;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.Recibo;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.PaginaOperacoes;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.Solicitacao;
import com.teste_cielo.backend.service.PortabilidadeService;

import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/portabilidades")
@Profile("!central")
public class PortabilidadeController {
    private final PortabilidadeService portabilidades;

    public PortabilidadeController(PortabilidadeService portabilidades) {
        this.portabilidades = portabilidades;
    }

    @PostMapping
    public ResponseEntity<Recibo> registrar(@RequestHeader(CentralHttpContrato.IDEMPOTENCIA) UUID chave,
                                             @RequestBody Solicitacao solicitacao, Principal usuario) {
        return ResponseEntity.accepted().body(portabilidades.registrar(chave, solicitacao, usuario.getName()));
    }

    @GetMapping
    public PaginaOperacoes listar(Principal usuario,
            @RequestParam(name = "convenioId", required = false) String convenio,
            @RequestParam(name = "cursor", required = false) Long cursor,
            @RequestParam(name = "limite", defaultValue = "10") int limite) {
        return portabilidades.listar(usuario.getName(), convenio, cursor, limite);
    }

    @GetMapping("/{id}")
    public Detalhe detalhar(@PathVariable("id") UUID id, Principal usuario) {
        return portabilidades.detalhar(id, usuario.getName());
    }
}
