package com.teste_cielo.backend.infra.central;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;

import com.teste_cielo.backend.contrato.AgendaContrato.SolicitacaoOptIn;
import com.teste_cielo.backend.contrato.CentralHttpContrato;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.Situacao;
import com.teste_cielo.backend.dominio.FalhaAplicacao.Tipo;
import com.teste_cielo.backend.dominio.FalhaAplicacao;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

class CentralHttpClientTests {
    private static final byte[] CORPO_ERRO_ENVIO = "{\"mensagem\":\"Solicitação recusada.\"}".getBytes(StandardCharsets.UTF_8);
    private final AssinaturaCentral hmac = new AssinaturaCentral("segredo-teste");
    private HttpServer servidor;
    private CentralHttpClient cliente;

    @BeforeEach
    void iniciarServidor() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.start();
        cliente = new CentralHttpClient("http://127.0.0.1:" + servidor.getAddress().getPort(), hmac, new JsonMapper());
    }

    @AfterEach
    void pararServidor() {
        servidor.stop(0);
    }

    @Test
    void recusaAgendaComCorpoAlterado() {
        responder(CentralHttpContrato.BASE_CENTRAL + "/beneficiarios/BEN-001/agenda", CentralHttpContrato.AGENDA,
                200, "[]", "[{}]");

        assertThatThrownBy(() -> cliente.consultarAgenda("BEN-001", "CONV-A"))
                .isInstanceOfSatisfying(FalhaAplicacao.class,
                        erro -> assertThat(erro.tipo()).isEqualTo(Tipo.RESPOSTA_INVALIDA_DA_CENTRAL));
    }

    @Test
    void recusaStatusAlteradoNoReciboDeAutorizacao() {
        String autorizacao = """
                {"id":"323ae11e-6ee4-4bab-87aa-82b0595159f3","beneficiarioId":"BEN-001","convenioId":"CONV-A"}
                """;
        responder(CentralHttpContrato.BASE_CENTRAL + CentralHttpContrato.CAMINHO_AUTORIZACOES, CentralHttpContrato.OPT_IN,
                201, autorizacao, 200, autorizacao);

        assertThatThrownBy(() -> cliente.autorizar(new SolicitacaoOptIn("BEN-001", "CONV-A")))
                .isInstanceOfSatisfying(FalhaAplicacao.class,
                        erro -> assertThat(erro.tipo()).isEqualTo(Tipo.RESPOSTA_INVALIDA_DA_CENTRAL));
    }

    @Test
    void mapeiaErroDeNegocioSomenteDepoisDeValidarAssinatura() {
        String mensagem = """
                {"mensagem":"Autorização necessária."}
                """;
        responder(CentralHttpContrato.BASE_CENTRAL + "/beneficiarios/BEN-001/agenda", CentralHttpContrato.AGENDA,
                403, mensagem, mensagem);

        assertThatThrownBy(() -> cliente.consultarAgenda("BEN-001", "CONV-A"))
                .isInstanceOfSatisfying(FalhaAplicacao.class,
                        erro -> assertThat(erro.tipo()).isEqualTo(Tipo.ACESSO_NEGADO));
    }

    @Test
    void trataErroDeEnvioSemAssinaturaComoRespostaInvalida() {
        responderEnvio(403, null);

        assertThatThrownBy(() -> cliente.enviar(UUID.randomUUID(), new byte[0]))
                .isInstanceOfSatisfying(FalhaAplicacao.class, erro -> {
                    assertThat(erro.tipo()).isEqualTo(Tipo.RESPOSTA_INVALIDA_DA_CENTRAL);
                    assertThat(erro.codigoIntegracao()).isEqualTo(502);
                });
    }

    @Test
    void rejeitaAssinaturaDeEnvioQueNaoCorrespondeAoStatus() {
        UUID chave = UUID.randomUUID();
        responderEnvio(409, assinarErroEnvio(422, chave));

        assertThatThrownBy(() -> cliente.enviar(chave, new byte[0]))
                .isInstanceOfSatisfying(FalhaAplicacao.class,
                        erro -> assertThat(erro.tipo()).isEqualTo(Tipo.RESPOSTA_INVALIDA_DA_CENTRAL));
    }

    @Test
    void rejeitaAssinaturaDeEnvioQueNaoCorrespondeAChave() {
        responderEnvio(409, assinarErroEnvio(409, UUID.randomUUID()));

        assertThatThrownBy(() -> cliente.enviar(UUID.randomUUID(), new byte[0]))
                .isInstanceOfSatisfying(FalhaAplicacao.class,
                        erro -> assertThat(erro.tipo()).isEqualTo(Tipo.RESPOSTA_INVALIDA_DA_CENTRAL));
    }

    @Test
    void mapeiaErroDeEnvioComAssinaturaValida() {
        UUID chave = UUID.randomUUID();
        responderEnvio(409, assinarErroEnvio(409, chave));

        assertThatThrownBy(() -> cliente.enviar(chave, new byte[0]))
                .isInstanceOfSatisfying(FalhaAplicacao.class, erro -> {
                    assertThat(erro.tipo()).isEqualTo(Tipo.CONFLITO);
                    assertThat(erro.codigoIntegracao()).isEqualTo(409);
                });
    }

    @ParameterizedTest
    @CsvSource({"400, REQUISICAO_INVALIDA, 400", "404, NAO_ENCONTRADO, 404", "422, PARCELA_INELEGIVEL, 422",
            "504, TEMPO_ESGOTADO, 504", "500, RESPOSTA_INVALIDA_DA_CENTRAL, 502"})
    void traduzFalhasHttpNaConsultaDeProtocolo(int status, Tipo tipo, int codigoIntegracao) {
        UUID protocolo = UUID.randomUUID();
        responderOperacao("/" + protocolo, CentralHttpContrato.RESULTADO, protocolo, status, "{}", null);

        assertThatThrownBy(() -> cliente.consultarPortabilidade(protocolo))
                .isInstanceOfSatisfying(FalhaAplicacao.class, erro -> {
                    assertThat(erro.tipo()).isEqualTo(tipo);
                    assertThat(erro.codigoIntegracao()).isEqualTo(codigoIntegracao);
                });
    }

    @ParameterizedTest
    @CsvSource(value = {"30|30", "90000|86400", "-2|0", "inválido|0", "Sat, 01 Jan 2000 00:00:00 GMT|0"}, delimiter = '|')
    void interpretaRetryAfterDaCentral(String cabecalho, long segundos) {
        UUID protocolo = UUID.randomUUID();
        responderOperacao("/" + protocolo, CentralHttpContrato.RESULTADO, protocolo, 200,
                "{\"status\":\"PENDENTE\"}", cabecalho);

        var consulta = cliente.consultarPortabilidade(protocolo);

        assertThat(consulta.resultado().status()).isEqualTo(Situacao.PENDENTE);
        assertThat(consulta.esperarAntesDeConsultar()).isEqualTo(Duration.ofSeconds(segundos));
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "{}", "{\"status\":\"REJEITADA\"}",
            "{\"status\":\"REJEITADA\",\"motivoRejeicao\":\" \"}"})
    void recusaResultadoAssinadoSemCamposObrigatorios(String corpo) {
        UUID protocolo = UUID.randomUUID();
        responderOperacao("/" + protocolo, CentralHttpContrato.RESULTADO, protocolo, 200, corpo, null);

        assertThatThrownBy(() -> cliente.consultarPortabilidade(protocolo))
                .isInstanceOfSatisfying(FalhaAplicacao.class, erro -> {
                    assertThat(erro.tipo()).isEqualTo(Tipo.RESPOSTA_INVALIDA_DA_CENTRAL);
                    assertThat(erro).hasMessage("Status inválido da Central.");
                });
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "{\"status\":\"PENDENTE\"}",
            "{\"protocolo\":\"323ae11e-6ee4-4bab-87aa-82b0595159f3\",\"status\":\"CONFIRMADA\"}"})
    void recusaReciboAssinadoSemProtocoloPendente(String corpo) {
        UUID chave = UUID.randomUUID();
        responderOperacao("", CentralHttpContrato.ACEITE, chave, 202, corpo, null);

        assertThatThrownBy(() -> cliente.enviar(chave, new byte[0]))
                .isInstanceOfSatisfying(FalhaAplicacao.class, erro -> {
                    assertThat(erro.tipo()).isEqualTo(Tipo.RESPOSTA_INVALIDA_DA_CENTRAL);
                    assertThat(erro).hasMessage("Recibo inválido.");
                });
    }

    @ParameterizedTest
    @CsvSource({"200, {, Formato de resposta inválido da Central.", "202, {}, Resposta inesperada da Central."})
    void recusaRespostaDaConsultaComFormatoOuStatusInvalido(int status, String corpo, String mensagem) {
        UUID protocolo = UUID.randomUUID();
        responderOperacao("/" + protocolo, CentralHttpContrato.RESULTADO, protocolo, status, corpo, null);

        assertThatThrownBy(() -> cliente.consultarPortabilidade(protocolo))
                .isInstanceOfSatisfying(FalhaAplicacao.class, erro -> {
                    assertThat(erro.tipo()).isEqualTo(Tipo.RESPOSTA_INVALIDA_DA_CENTRAL);
                    assertThat(erro).hasMessage(mensagem);
                });
    }

    @ParameterizedTest
    @CsvSource({"200, {, Formato de resposta inválido da Central.", "202, {}, Resposta inesperada da Central."})
    void recusaAgendaComFormatoOuStatusInvalido(int status, String corpo, String mensagem) {
        responder(CentralHttpContrato.BASE_CENTRAL + "/beneficiarios/BEN-001/agenda", CentralHttpContrato.AGENDA,
                status, corpo, corpo);

        assertThatThrownBy(() -> cliente.consultarAgenda("BEN-001", "CONV-A"))
                .isInstanceOfSatisfying(FalhaAplicacao.class, erro -> {
                    assertThat(erro.tipo()).isEqualTo(Tipo.RESPOSTA_INVALIDA_DA_CENTRAL);
                    assertThat(erro).hasMessage(mensagem);
                });
    }

    private void responderOperacao(String caminho, String contexto, UUID id, int status, String corpo, String retryAfter) {
        servidor.createContext(CentralHttpContrato.OPERACOES + caminho, troca -> {
            try (troca) {
                troca.getRequestBody().readAllBytes();
                byte[] bytes = corpo.getBytes(StandardCharsets.UTF_8);
                troca.getResponseHeaders().set(CentralHttpContrato.ASSINATURA, hmac.assinar(contexto, id, bytes));
                troca.getResponseHeaders().set("Content-Type", "application/json");
                if (retryAfter != null) troca.getResponseHeaders().set("Retry-After", retryAfter);
                troca.sendResponseHeaders(status, bytes.length);
                troca.getResponseBody().write(bytes);
            }
        });
    }

    private String assinarErroEnvio(int status, UUID chave) {
        return hmac.assinar(CentralHttpContrato.contextoResposta(CentralHttpContrato.ENVIO, status), chave, CORPO_ERRO_ENVIO);
    }

    private void responderEnvio(int status, String assinatura) {
        servidor.createContext(CentralHttpContrato.OPERACOES, troca -> {
            try (troca) {
                troca.getRequestBody().readAllBytes();
                if (assinatura != null) troca.getResponseHeaders().set(CentralHttpContrato.ASSINATURA, assinatura);
                troca.getResponseHeaders().set("Content-Type", "application/json");
                troca.sendResponseHeaders(status, CORPO_ERRO_ENVIO.length);
                troca.getResponseBody().write(CORPO_ERRO_ENVIO);
            }
        });
    }

    private void responder(String caminho, String operacao, int status, String assinado, String enviado) {
        responder(caminho, operacao, status, assinado, status, enviado);
    }

    private void responder(String caminho, String operacao, int statusAssinado, String assinado, int status, String enviado) {
        servidor.createContext(caminho, troca -> {
            try (troca) {
                troca.getRequestBody().readAllBytes();
                UUID id = UUID.fromString(troca.getRequestHeaders().getFirst(CentralHttpContrato.REQUISICAO_ID));
                var assinatura = hmac.assinar(CentralHttpContrato.contextoResposta(operacao, statusAssinado), id,
                        assinado.getBytes(StandardCharsets.UTF_8));
                byte[] corpo = enviado.getBytes(StandardCharsets.UTF_8);
                troca.getResponseHeaders().set(CentralHttpContrato.ASSINATURA, assinatura);
                troca.getResponseHeaders().set("Content-Type", "application/json");
                troca.sendResponseHeaders(status, corpo.length);
                troca.getResponseBody().write(corpo);
            }
        });
    }
}
