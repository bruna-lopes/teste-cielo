package com.teste_cielo.backend.service;

import java.util.List;

import com.teste_cielo.backend.contrato.AgendaContrato.AutorizacaoRegistrada;
import com.teste_cielo.backend.contrato.AgendaContrato.Parcela;
import com.teste_cielo.backend.contrato.AgendaContrato.SolicitacaoOptIn;
import com.teste_cielo.backend.dominio.FalhaAplicacao.Tipo;
import com.teste_cielo.backend.dominio.FalhaAplicacao;
import com.teste_cielo.backend.service.porta.CentralConvenios;
import com.teste_cielo.backend.service.porta.RepositorioPortabilidade;

public class AgendaService {
    private final CentralConvenios central;
    private final RepositorioPortabilidade acompanhamento;

    public AgendaService(CentralConvenios central, RepositorioPortabilidade acompanhamento) {
        this.central = central;
        this.acompanhamento = acompanhamento;
    }

    public AutorizacaoRegistrada autorizar(SolicitacaoOptIn solicitacao, String usuario) {
        exigirBeneficiario(solicitacao.beneficiarioId(), usuario);
        return central.autorizar(solicitacao);
    }

    public List<Parcela> consultar(String beneficiarioId, String convenioId, String usuario) {
        exigirBeneficiario(beneficiarioId, usuario);
        var agenda = central.consultarAgenda(beneficiarioId, convenioId);
        var atualizadas = acompanhamento.situacoesDasParcelas(beneficiarioId, convenioId);
        return agenda.stream().map(parcela -> new Parcela(parcela.parcelaId(), parcela.convenioId(),
                parcela.valor(), parcela.dataDesconto(), atualizadas.getOrDefault(parcela.parcelaId(), parcela.status())))
                .toList();
    }

    private void exigirBeneficiario(String beneficiario, String usuario) {
        if (beneficiario == null || beneficiario.isBlank()) {
            throw new FalhaAplicacao(Tipo.REQUISICAO_INVALIDA, "Informe o beneficiário.");
        }
        if (!usuario.equals(beneficiario)) {
            throw new FalhaAplicacao(Tipo.ACESSO_NEGADO, "Beneficiário fora do escopo do usuário.");
        }
    }
}
