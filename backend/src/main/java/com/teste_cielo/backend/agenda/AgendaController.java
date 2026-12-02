package com.teste_cielo.backend.agenda;

import java.security.Principal;
import java.util.List;

import com.teste_cielo.backend.agenda.AgendaContrato.Autorizacao;
import com.teste_cielo.backend.agenda.AgendaContrato.Parcela;
import com.teste_cielo.backend.agenda.AgendaContrato.SolicitacaoOptIn;
import com.teste_cielo.backend.central.CentralHttpClient;
import com.teste_cielo.backend.agenda.AgendaContrato.StatusParcela;
import com.teste_cielo.backend.portabilidade.AcompanhamentoRepository;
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
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
@Profile("!central")
public class AgendaController {
    private final CentralHttpClient central;
    private final AcompanhamentoRepository acompanhamento;

    public AgendaController(CentralHttpClient central, AcompanhamentoRepository acompanhamento) {
        this.central = central;
        this.acompanhamento = acompanhamento;
    }

    @PostMapping("/autorizacoes")
    public ResponseEntity<Autorizacao> autorizar(@RequestBody SolicitacaoOptIn solicitacao, Principal usuario) {
        exigirBeneficiario(solicitacao.beneficiarioId(), usuario);
        return central.autorizar(solicitacao);
    }

    @GetMapping("/beneficiarios/{beneficiarioId}/agenda")
    public ResponseEntity<List<Parcela>> consultarAgenda(@PathVariable("beneficiarioId") String beneficiarioId,
                                                        @RequestParam("convenioId") String convenioId, Principal usuario) {
        exigirBeneficiario(beneficiarioId, usuario);
        var agenda = central.consultarAgenda(beneficiarioId, convenioId).getBody();
        var atualizadas = acompanhamento.situacoesDasParcelas(beneficiarioId, convenioId);
        return ResponseEntity.ok(agenda.stream().map(p -> {
            StatusParcela status = atualizadas.getOrDefault(p.parcelaId(), p.status());
            return new Parcela(p.parcelaId(), p.convenioId(), p.valor(), p.dataDesconto(), status);
        }).toList());
    }

    private void exigirBeneficiario(String beneficiario, Principal usuario) {
        if (beneficiario == null || beneficiario.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Informe o beneficiário.");
        }
        if (!usuario.getName().equals(beneficiario)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Beneficiário fora do escopo do usuário.");
        }
    }
}
