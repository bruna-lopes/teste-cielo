package com.teste_cielo.backend.central;

import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.IntPredicate;

import com.teste_cielo.backend.agenda.AgendaContrato;
import com.teste_cielo.backend.agenda.AgendaContrato.Autorizacao;
import com.teste_cielo.backend.agenda.AgendaContrato.Parcela;
import com.teste_cielo.backend.agenda.AgendaContrato.SolicitacaoOptIn;
import com.teste_cielo.backend.portabilidade.AssinaturaCentral;
import com.teste_cielo.backend.portabilidade.PortabilidadeContrato;
import com.teste_cielo.backend.portabilidade.PortabilidadeContrato.Recibo;
import com.teste_cielo.backend.portabilidade.PortabilidadeContrato.Situacao;
import com.teste_cielo.backend.portabilidade.PortabilidadeContrato.StatusCentral;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.core.type.TypeReference;

@Component
@Profile("!central")
public class CentralHttpClient {
    private static final TypeReference<List<Parcela>> PARCELAS = new TypeReference<>() {};
    private static final TypeReference<Autorizacao> AUTORIZACAO = new TypeReference<>() {};
    private static final String OPERACOES = "/mock/central-convenios/operacoes-portabilidade";
    private final RestClient central;
    private final AssinaturaCentral hmac;
    private final ObjectMapper json;

    public CentralHttpClient(@Value("${central.base-url:http://127.0.0.1:8081}") String enderecoCentral,
                             AssinaturaCentral hmac, ObjectMapper json) {
        var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(3));
        central = RestClient.builder().baseUrl(enderecoCentral).requestFactory(factory).build();
        this.hmac = hmac;
        this.json = json;
    }

    public ResponseEntity<Autorizacao> autorizar(SolicitacaoOptIn solicitacao) {
        UUID id = UUID.randomUUID();
        byte[] corpo = json.writeValueAsBytes(solicitacao);
        return chamarAgenda(http -> http.post().uri(AgendaContrato.BASE_CENTRAL + AgendaContrato.CAMINHO_AUTORIZACOES)
                .contentType(MediaType.APPLICATION_JSON)
                .header(AgendaContrato.REQUISICAO_ID, id.toString())
                .header(PortabilidadeContrato.ASSINATURA, hmac.assinar(AgendaContrato.OPT_IN, id, corpo))
                .body(corpo).retrieve().onStatus(HttpStatusCode::isError, (req, res) -> {}).toEntity(byte[].class),
                AgendaContrato.OPT_IN, id, status -> status == 200 || status == 201, AUTORIZACAO);
    }

    public ResponseEntity<List<Parcela>> consultarAgenda(String beneficiarioId, String convenioId) {
        UUID id = UUID.randomUUID();
        byte[] identificacao = json.writeValueAsBytes(new SolicitacaoOptIn(beneficiarioId, convenioId));
        return chamarAgenda(http -> http.get()
                .uri(AgendaContrato.BASE_CENTRAL + AgendaContrato.CAMINHO_AGENDA + "?convenioId={convenio}",
                        beneficiarioId, convenioId)
                .header(AgendaContrato.REQUISICAO_ID, id.toString())
                .header(PortabilidadeContrato.ASSINATURA, hmac.assinar(AgendaContrato.AGENDA, id, identificacao))
                .retrieve().onStatus(HttpStatusCode::isError, (req, res) -> {}).toEntity(byte[].class),
                AgendaContrato.AGENDA, id, status -> status == 200, PARCELAS);
    }

    private <T> ResponseEntity<T> chamarAgenda(Function<RestClient, ResponseEntity<byte[]>> chamada,
            String operacao, UUID id, IntPredicate sucesso, TypeReference<T> tipo) {
        return chamar(http -> {
            var resposta = chamada.apply(http);
            int status = resposta.getStatusCode().value();
            byte[] corpo = verificarResposta(resposta, AgendaContrato.contextoResposta(operacao, status), id);
            if (resposta.getStatusCode().isError()) {
                throw new ResponseStatusException(statusDaCentral(status), "A Central não pôde atender à solicitação.");
            }
            if (!sucesso.test(status)) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Resposta inesperada da Central.");
            }
            try {
                return ResponseEntity.status(status).body(json.readValue(corpo, tipo));
            } catch (JacksonException e) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Formato de resposta inválido da Central.", e);
            }
        });
    }

    public Recibo enviar(UUID chave, byte[] corpo) {
        var resposta = chamar(http -> http.post().uri(OPERACOES).contentType(MediaType.APPLICATION_JSON)
                .header(PortabilidadeContrato.IDEMPOTENCIA, chave.toString())
                .header(PortabilidadeContrato.ASSINATURA, hmac.assinar(PortabilidadeContrato.ENVIO, chave, corpo))
                .body(corpo).retrieve().toEntity(byte[].class));
        Recibo recibo = lerRespostaAssinada(resposta, HttpStatus.ACCEPTED, PortabilidadeContrato.ACEITE, chave, Recibo.class);
        if (recibo == null || recibo.protocolo() == null || !"PENDENTE".equals(recibo.status())) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Recibo inválido.");
        }
        return recibo;
    }

    public Consulta consultarPortabilidade(UUID protocolo) {
        var resposta = chamar(http -> http.get().uri(OPERACOES + "/{protocolo}", protocolo)
                .header(PortabilidadeContrato.ASSINATURA, hmac.assinar(PortabilidadeContrato.CONSULTA, protocolo, new byte[0]))
                .retrieve().toEntity(byte[].class));
        StatusCentral status = lerRespostaAssinada(resposta, HttpStatus.OK, PortabilidadeContrato.RESULTADO,
                protocolo, StatusCentral.class);
        if (status == null || status.status() == null || (status.status() == Situacao.REJEITADA
                && (status.motivoRejeicao() == null || status.motivoRejeicao().isBlank()))) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Status inválido da Central.");
        }
        return new Consulta(status, resposta.getHeaders().getFirst("Retry-After"));
    }

    private <T> T lerRespostaAssinada(ResponseEntity<byte[]> resposta, HttpStatus status, String contexto, UUID id,
                                      Class<T> tipo) {
        if (!resposta.getStatusCode().equals(status)) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Resposta inesperada da Central.");
        }
        byte[] corpo = verificarResposta(resposta, contexto, id);
        try {
            return json.readValue(corpo, tipo);
        } catch (JacksonException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Formato de resposta inválido da Central.", e);
        }
    }

    private byte[] verificarResposta(ResponseEntity<byte[]> resposta, String contexto, UUID id) {
        byte[] corpo = resposta.getBody();
        if (corpo == null || !hmac.verificar(contexto, id, corpo,
                resposta.getHeaders().getFirst(PortabilidadeContrato.ASSINATURA))) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Resposta da Central sem assinatura válida.");
        }
        return corpo;
    }

    private <T> ResponseEntity<T> chamar(Function<RestClient, ResponseEntity<T>> chamada) {
        try {
            ResponseEntity<T> resposta = chamada.apply(central);
            if (!resposta.getStatusCode().is2xxSuccessful() || resposta.getBody() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Resposta inesperada da Central.");
            }
            return resposta;
        } catch (ResourceAccessException e) {
            if (e.getCause() instanceof HttpTimeoutException || e.getCause() instanceof SocketTimeoutException) {
                throw new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT, "Tempo de resposta da Central excedido.", e);
            }
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Central indisponível.", e);
        } catch (RestClientResponseException e) {
            throw new ResponseStatusException(statusDaCentral(e.getStatusCode().value()),
                    "A Central não pôde atender à solicitação.", e);
        } catch (RestClientException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Resposta inválida da Central.", e);
        }
    }

    private HttpStatus statusDaCentral(int status) {
        return switch (status) {
            case 400 -> HttpStatus.BAD_REQUEST;
            case 403 -> HttpStatus.FORBIDDEN;
            case 404 -> HttpStatus.NOT_FOUND;
            case 409 -> HttpStatus.CONFLICT;
            case 422 -> HttpStatus.UNPROCESSABLE_CONTENT;
            case 504 -> HttpStatus.GATEWAY_TIMEOUT;
            default -> HttpStatus.BAD_GATEWAY;
        };
    }

    public record Consulta(StatusCentral resultado, String retryAfter) {}
}
