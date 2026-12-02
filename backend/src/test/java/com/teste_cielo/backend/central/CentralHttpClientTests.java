package com.teste_cielo.backend.central;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import com.sun.net.httpserver.HttpServer;
import com.teste_cielo.backend.agenda.AgendaContrato;
import com.teste_cielo.backend.agenda.AgendaContrato.SolicitacaoOptIn;
import com.teste_cielo.backend.portabilidade.AssinaturaCentral;
import com.teste_cielo.backend.portabilidade.PortabilidadeContrato;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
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
        responder(AgendaContrato.BASE_CENTRAL + "/beneficiarios/BEN-001/agenda", AgendaContrato.AGENDA,
                200, "[]", "[{}]");

        assertThatThrownBy(() -> cliente.consultarAgenda("BEN-001", "CONV-A"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        erro -> assertThat(erro.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY));
    }

    @Test
    void recusaStatusAlteradoNoReciboDeAutorizacao() {
        String autorizacao = """
                {"id":"323ae11e-6ee4-4bab-87aa-82b0595159f3","beneficiarioId":"BEN-001","convenioId":"CONV-A"}
                """;
        responder(AgendaContrato.BASE_CENTRAL + AgendaContrato.CAMINHO_AUTORIZACOES, AgendaContrato.OPT_IN,
                201, autorizacao, 200, autorizacao);

        assertThatThrownBy(() -> cliente.autorizar(new SolicitacaoOptIn("BEN-001", "CONV-A")))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        erro -> assertThat(erro.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY));
    }

    @Test
    void mapeiaErroDeNegocioSomenteDepoisDeValidarAssinatura() {
        String mensagem = """
                {"mensagem":"Autorização necessária."}
                """;
        responder(AgendaContrato.BASE_CENTRAL + "/beneficiarios/BEN-001/agenda", AgendaContrato.AGENDA,
                403, mensagem, mensagem);

        assertThatThrownBy(() -> cliente.consultarAgenda("BEN-001", "CONV-A"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        erro -> assertThat(erro.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    private void responder(String caminho, String operacao, int status, String assinado, String enviado) {
        responder(caminho, operacao, status, assinado, status, enviado);
    }

    private void responder(String caminho, String operacao, int statusAssinado, String assinado, int status, String enviado) {
        servidor.createContext(caminho, troca -> {
            try (troca) {
                troca.getRequestBody().readAllBytes();
                UUID id = UUID.fromString(troca.getRequestHeaders().getFirst(AgendaContrato.REQUISICAO_ID));
                var assinatura = hmac.assinar(AgendaContrato.contextoResposta(operacao, statusAssinado), id,
                        assinado.getBytes(StandardCharsets.UTF_8));
                byte[] corpo = enviado.getBytes(StandardCharsets.UTF_8);
                troca.getResponseHeaders().set(PortabilidadeContrato.ASSINATURA, assinatura);
                troca.getResponseHeaders().set("Content-Type", "application/json");
                troca.sendResponseHeaders(status, corpo.length);
                troca.getResponseBody().write(corpo);
            }
        });
    }
}
