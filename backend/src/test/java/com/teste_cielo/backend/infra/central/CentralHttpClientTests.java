package com.teste_cielo.backend.infra.central;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import com.teste_cielo.backend.contrato.AgendaContrato.SolicitacaoOptIn;
import com.teste_cielo.backend.contrato.CentralHttpContrato;
import com.teste_cielo.backend.dominio.FalhaAplicacao.Tipo;
import com.teste_cielo.backend.dominio.FalhaAplicacao;
import com.teste_cielo.backend.infra.central.AssinaturaCentral;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class CentralHttpClientTests {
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
