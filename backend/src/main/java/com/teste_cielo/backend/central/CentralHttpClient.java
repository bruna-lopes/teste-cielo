package com.teste_cielo.backend.central;

import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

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
import org.springframework.core.ParameterizedTypeReference;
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

@Component
@Profile("!central")
public class CentralHttpClient {
    private static final ParameterizedTypeReference<List<Parcela>> PARCELAS = new ParameterizedTypeReference<>() {};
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
        return chamar(http -> http.post().uri("/mock/central-convenios/autorizacoes")
                .body(solicitacao).retrieve().toEntity(Autorizacao.class));
    }

    public ResponseEntity<List<Parcela>> consultarAgenda(String beneficiarioId, String convenioId) {
        return chamar(http -> http.get()
                .uri("/mock/central-convenios/beneficiarios/{id}/agenda?convenioId={convenio}", beneficiarioId, convenioId)
                .retrieve().toEntity(PARCELAS));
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
        byte[] corpo = resposta.getBody();
        if (!resposta.getStatusCode().equals(status) || !hmac.verificar(contexto, id, corpo,
                resposta.getHeaders().getFirst(PortabilidadeContrato.ASSINATURA))) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Resposta da Central sem assinatura válida.");
        }
        try {
            return json.readValue(corpo, tipo);
        } catch (JacksonException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Formato de resposta inválido da Central.", e);
        }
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
            HttpStatus status = switch (e.getStatusCode().value()) {
                case 400 -> HttpStatus.BAD_REQUEST;
                case 403 -> HttpStatus.FORBIDDEN;
                case 404 -> HttpStatus.NOT_FOUND;
                case 409 -> HttpStatus.CONFLICT;
                case 422 -> HttpStatus.UNPROCESSABLE_CONTENT;
                case 504 -> HttpStatus.GATEWAY_TIMEOUT;
                default -> HttpStatus.BAD_GATEWAY;
            };
            throw new ResponseStatusException(status, "A Central não pôde atender à solicitação.", e);
        } catch (RestClientException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Resposta inválida da Central.", e);
        }
    }

    public record Consulta(StatusCentral resultado, String retryAfter) {}
}
