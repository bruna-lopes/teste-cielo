package com.teste_cielo.backend.portabilidade;

import java.util.HashSet;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.teste_cielo.backend.agenda.AgendaContrato.Parcela;
import com.teste_cielo.backend.agenda.AgendaContrato.StatusParcela;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public final class PortabilidadeContrato {
    public static final String IDEMPOTENCIA = "Idempotency-Key";
    public static final String ASSINATURA = "X-Central-Signature";
    public static final String ENVIO = "POST /mock/central-convenios/operacoes-portabilidade";
    public static final String ACEITE = "202 /mock/central-convenios/operacoes-portabilidade";
    public static final String CONSULTA = "GET /mock/central-convenios/operacoes-portabilidade";
    public static final String RESULTADO = "200 /mock/central-convenios/operacoes-portabilidade";

    private PortabilidadeContrato() {}

    public record ContaRecebimento(String banco, String agencia, String conta) {}

    public record Solicitacao(String beneficiarioId, String convenioId, List<String> parcelas,
                              String credorCessionario, ContaRecebimento contaRecebimento) {}

    public record Recibo(UUID protocolo, String status) {
        public Recibo(UUID protocolo) {
            this(protocolo, "PENDENTE");
        }
    }

    public enum Situacao { PENDENTE, CONFIRMADA, REJEITADA }

    public record StatusCentral(Situacao status, String motivoRejeicao) {}

    public static Solicitacao normalizar(Solicitacao pedido) {
        if (pedido == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Informe a solicitação.");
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
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Confira as parcelas e a conta de recebimento.");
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
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "Uma ou mais parcelas não são elegíveis.");
        }
    }

    private static boolean identificador(String valor) {
        return corresponde(valor, "[A-Za-z0-9_-]{1,64}");
    }

    private static boolean corresponde(String valor, String expressao) {
        return valor != null && valor.matches(expressao);
    }
}
