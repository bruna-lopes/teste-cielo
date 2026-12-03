package com.teste_cielo.backend.contrato;

public final class CentralHttpContrato {
    public static final String BASE_CENTRAL = "/mock/central-convenios";
    public static final String CAMINHO_AUTORIZACOES = "/autorizacoes";
    public static final String CAMINHO_AGENDA = "/beneficiarios/{beneficiarioId}/agenda";
    public static final String REQUISICAO_ID = "X-Central-Request-Id";
    public static final String OPT_IN = "POST " + BASE_CENTRAL + CAMINHO_AUTORIZACOES;
    public static final String AGENDA = "GET " + BASE_CENTRAL + CAMINHO_AGENDA;

    public static final String IDEMPOTENCIA = "Idempotency-Key";
    public static final String ASSINATURA = "X-Central-Signature";
    public static final String CAMINHO_OPERACOES = "/operacoes-portabilidade";
    public static final String OPERACOES = BASE_CENTRAL + CAMINHO_OPERACOES;
    public static final String ENVIO = "POST " + OPERACOES;
    public static final String ACEITE = "202 " + OPERACOES;
    public static final String CONSULTA = "GET " + OPERACOES;
    public static final String RESULTADO = "200 " + OPERACOES;

    private CentralHttpContrato() {}

    public static String contextoResposta(String operacao, int status) {
        return status + " " + operacao;
    }
}
