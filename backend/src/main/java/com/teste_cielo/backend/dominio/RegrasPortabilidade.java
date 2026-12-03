package com.teste_cielo.backend.dominio;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Collection;
import java.util.HashSet;
import java.util.HexFormat;

import com.teste_cielo.backend.contrato.AgendaContrato.Parcela;
import com.teste_cielo.backend.contrato.AgendaContrato.StatusParcela;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.Solicitacao;
import com.teste_cielo.backend.dominio.FalhaAplicacao.Tipo;

public final class RegrasPortabilidade {
    private RegrasPortabilidade() {}

    public static Solicitacao normalizar(Solicitacao pedido) {
        if (pedido == null) {
            throw new FalhaAplicacao(Tipo.REQUISICAO_INVALIDA, "Informe a solicitação.");
        }
        var conta = pedido.contaRecebimento();
        if (!identificador(pedido.beneficiarioId()) || !identificador(pedido.convenioId())
                || !identificador(pedido.credorCessionario()) || pedido.parcelas() == null
                || pedido.parcelas().isEmpty() || pedido.parcelas().size() > 100
                || pedido.parcelas().stream().anyMatch(parcela -> !identificador(parcela))
                || new HashSet<>(pedido.parcelas()).size() != pedido.parcelas().size()
                || conta == null || !corresponde(conta.banco(), "[0-9]{3}")
                || !corresponde(conta.agencia(), "[0-9]{1,8}(-[0-9Xx])?")
                || !corresponde(conta.conta(), "[0-9]{1,16}(-[0-9Xx])?")) {
            throw new FalhaAplicacao(Tipo.REQUISICAO_INVALIDA, "Confira as parcelas e a conta de recebimento.");
        }
        return new Solicitacao(pedido.beneficiarioId(), pedido.convenioId(), pedido.parcelas().stream().sorted().toList(),
                pedido.credorCessionario(), conta);
    }

    public static void exigirParcelasElegiveis(Collection<Parcela> agenda, Solicitacao pedido) {
        var elegiveis = new HashSet<String>();
        for (Parcela parcela : agenda) {
            if (parcela.status() == StatusParcela.ABERTA && pedido.convenioId().equals(parcela.convenioId())) {
                elegiveis.add(parcela.parcelaId());
            }
        }
        if (!elegiveis.containsAll(pedido.parcelas())) {
            throw new FalhaAplicacao(Tipo.PARCELA_INELEGIVEL, "Uma ou mais parcelas não são elegíveis.");
        }
    }

    private static boolean identificador(String valor) {
        return corresponde(valor, "[A-Za-z0-9_-]{1,64}");
    }

    private static boolean corresponde(String valor, String expressao) {
        return valor != null && valor.matches(expressao);
    }

    public static String hash(byte[] corpo) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(corpo));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("SHA-256 indisponível.", e);
        }
    }
}
