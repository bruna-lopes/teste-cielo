package com.teste_cielo.backend.dominio;

public final class FalhaAplicacao extends RuntimeException {
    public enum Tipo {
        REQUISICAO_INVALIDA, NAO_AUTORIZADO, ACESSO_NEGADO, NAO_ENCONTRADO, CONFLITO, PARCELA_INELEGIVEL,
        RESPOSTA_INVALIDA_DA_CENTRAL, CENTRAL_INDISPONIVEL, TEMPO_ESGOTADO
    }

    private final Tipo tipo;
    private final int codigoIntegracao;

    public FalhaAplicacao(Tipo tipo, String mensagem) {
        this(tipo, mensagem, 0, null);
    }

    public FalhaAplicacao(Tipo tipo, String mensagem, int codigoIntegracao, Throwable causa) {
        super(mensagem, causa);
        this.tipo = tipo;
        this.codigoIntegracao = codigoIntegracao;
    }

    public int codigoIntegracao() {
        return codigoIntegracao;
    }

    public Tipo tipo() {
        return tipo;
    }
}
