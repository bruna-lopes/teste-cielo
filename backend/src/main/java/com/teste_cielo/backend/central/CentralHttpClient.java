package com.teste_cielo.backend.central;

import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.List;
import java.util.function.Function;

import com.teste_cielo.backend.agenda.AgendaContrato.Parcela;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

@Component
@Profile("!central")
public class CentralHttpClient {
    private static final ParameterizedTypeReference<List<Parcela>> PARCELAS = new ParameterizedTypeReference<>() {};
    private final RestClient central;

    public CentralHttpClient(@Value("${central.base-url:http://127.0.0.1:8081}") String enderecoCentral) {
        var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(3));
        central = RestClient.builder().baseUrl(enderecoCentral).requestFactory(factory).build();
    }

    public ResponseEntity<List<Parcela>> consultarAgenda(String beneficiarioId, String convenioId) {
        return chamar(http -> http.get()
                .uri("/mock/central-convenios/beneficiarios/{id}/agenda?convenioId={convenio}", beneficiarioId, convenioId)
                .retrieve().toEntity(PARCELAS));
    }

    public <T> ResponseEntity<T> chamar(Function<RestClient, ResponseEntity<T>> chamada) {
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
}
