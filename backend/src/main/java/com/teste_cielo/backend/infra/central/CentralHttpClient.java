package com.teste_cielo.backend.infra.central;

import java.net.SocketTimeoutException;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.IntPredicate;

import com.teste_cielo.backend.contrato.AgendaContrato.Autorizacao;
import com.teste_cielo.backend.contrato.AgendaContrato.AutorizacaoRegistrada;
import com.teste_cielo.backend.contrato.AgendaContrato.Parcela;
import com.teste_cielo.backend.contrato.AgendaContrato.SolicitacaoOptIn;
import com.teste_cielo.backend.contrato.CentralHttpContrato;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.Recibo;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.Situacao;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.StatusCentral;
import com.teste_cielo.backend.dominio.FalhaAplicacao.Tipo;
import com.teste_cielo.backend.dominio.FalhaAplicacao;
import com.teste_cielo.backend.service.porta.CentralConvenios;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Component
@Profile("!central")
public class CentralHttpClient implements CentralConvenios {
    private static final TypeReference<List<Parcela>> PARCELAS = new TypeReference<>() {};
    private static final TypeReference<Autorizacao> AUTORIZACAO = new TypeReference<>() {};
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

    @Override
    public AutorizacaoRegistrada autorizar(SolicitacaoOptIn solicitacao) {
        UUID id = UUID.randomUUID();
        byte[] corpo = json.writeValueAsBytes(solicitacao);
        var resposta = chamarAgenda(http -> http.post().uri(CentralHttpContrato.BASE_CENTRAL + CentralHttpContrato.CAMINHO_AUTORIZACOES)
                .contentType(MediaType.APPLICATION_JSON)
                .header(CentralHttpContrato.REQUISICAO_ID, id.toString())
                .header(CentralHttpContrato.ASSINATURA, hmac.assinar(CentralHttpContrato.OPT_IN, id, corpo))
                .body(corpo).retrieve().onStatus(HttpStatusCode::isError, (req, res) -> {}).toEntity(byte[].class),
                CentralHttpContrato.OPT_IN, id, status -> status == 200 || status == 201, AUTORIZACAO);
        return new AutorizacaoRegistrada(resposta.getBody(), resposta.getStatusCode().value() == 201);
    }

    @Override
    public List<Parcela> consultarAgenda(String beneficiarioId, String convenioId) {
        UUID id = UUID.randomUUID();
        byte[] identificacao = json.writeValueAsBytes(new SolicitacaoOptIn(beneficiarioId, convenioId));
        return chamarAgenda(http -> http.get()
                .uri(CentralHttpContrato.BASE_CENTRAL + CentralHttpContrato.CAMINHO_AGENDA + "?convenioId={convenio}",
                        beneficiarioId, convenioId)
                .header(CentralHttpContrato.REQUISICAO_ID, id.toString())
                .header(CentralHttpContrato.ASSINATURA, hmac.assinar(CentralHttpContrato.AGENDA, id, identificacao))
                .retrieve().onStatus(HttpStatusCode::isError, (req, res) -> {}).toEntity(byte[].class),
                CentralHttpContrato.AGENDA, id, status -> status == 200, PARCELAS).getBody();
    }

    private <T> ResponseEntity<T> chamarAgenda(Function<RestClient, ResponseEntity<byte[]>> chamada,
            String operacao, UUID id, IntPredicate sucesso, TypeReference<T> tipo) {
        return chamar(http -> {
            var resposta = chamada.apply(http);
            int status = resposta.getStatusCode().value();
            byte[] corpo = verificarResposta(resposta, CentralHttpContrato.contextoResposta(operacao, status), id);
            if (resposta.getStatusCode().isError()) {
                throw falha(statusDaCentral(status), "A Central não pôde atender à solicitação.");
            }
            if (!sucesso.test(status)) {
                throw falha(HttpStatus.BAD_GATEWAY, "Resposta inesperada da Central.");
            }
            try {
                return ResponseEntity.status(status).body(json.readValue(corpo, tipo));
            } catch (JacksonException e) {
                throw falha(HttpStatus.BAD_GATEWAY, "Formato de resposta inválido da Central.", e);
            }
        });
    }

    @Override
    public Recibo enviar(UUID chave, byte[] corpo) {
        var resposta = chamar(http -> {
            var retorno = http.post().uri(CentralHttpContrato.OPERACOES).contentType(MediaType.APPLICATION_JSON)
                    .header(CentralHttpContrato.IDEMPOTENCIA, chave.toString())
                    .header(CentralHttpContrato.ASSINATURA, hmac.assinar(CentralHttpContrato.ENVIO, chave, corpo))
                    .body(corpo).retrieve().onStatus(HttpStatusCode::isError, (req, res) -> {}).toEntity(byte[].class);
            if (retorno.getStatusCode().isError()) {
                int status = retorno.getStatusCode().value();
                verificarResposta(retorno, CentralHttpContrato.contextoResposta(CentralHttpContrato.ENVIO, status), chave);
                throw falha(statusDaCentral(status), "A Central não pôde atender à solicitação.");
            }
            return retorno;
        });
        Recibo recibo = lerRespostaAssinada(resposta, HttpStatus.ACCEPTED, CentralHttpContrato.ACEITE, chave, Recibo.class);
        if (recibo == null || recibo.protocolo() == null || !"PENDENTE".equals(recibo.status())) {
            throw falha(HttpStatus.BAD_GATEWAY, "Recibo inválido.");
        }
        return recibo;
    }

    @Override
    public Consulta consultarPortabilidade(UUID protocolo) {
        var resposta = chamar(http -> http.get().uri(CentralHttpContrato.OPERACOES + "/{protocolo}", protocolo)
                .header(CentralHttpContrato.ASSINATURA, hmac.assinar(CentralHttpContrato.CONSULTA, protocolo, new byte[0]))
                .retrieve().toEntity(byte[].class));
        StatusCentral status = lerRespostaAssinada(resposta, HttpStatus.OK, CentralHttpContrato.RESULTADO,
                protocolo, StatusCentral.class);
        if (status == null || status.status() == null || (status.status() == Situacao.REJEITADA
                && (status.motivoRejeicao() == null || status.motivoRejeicao().isBlank()))) {
            throw falha(HttpStatus.BAD_GATEWAY, "Status inválido da Central.");
        }
        return new Consulta(status, esperaSolicitada(resposta.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)));
    }

    private <T> T lerRespostaAssinada(ResponseEntity<byte[]> resposta, HttpStatus status, String contexto, UUID id,
                                      Class<T> tipo) {
        if (!resposta.getStatusCode().equals(status)) {
            throw falha(HttpStatus.BAD_GATEWAY, "Resposta inesperada da Central.");
        }
        byte[] corpo = verificarResposta(resposta, contexto, id);
        try {
            return json.readValue(corpo, tipo);
        } catch (JacksonException e) {
            throw falha(HttpStatus.BAD_GATEWAY, "Formato de resposta inválido da Central.", e);
        }
    }

    private byte[] verificarResposta(ResponseEntity<byte[]> resposta, String contexto, UUID id) {
        byte[] corpo = resposta.getBody();
        if (corpo == null || !hmac.verificar(contexto, id, corpo,
                resposta.getHeaders().getFirst(CentralHttpContrato.ASSINATURA))) {
            throw falha(HttpStatus.BAD_GATEWAY, "Resposta da Central sem assinatura válida.");
        }
        return corpo;
    }

    private <T> ResponseEntity<T> chamar(Function<RestClient, ResponseEntity<T>> chamada) {
        try {
            ResponseEntity<T> resposta = chamada.apply(central);
            if (!resposta.getStatusCode().is2xxSuccessful() || resposta.getBody() == null) {
                throw falha(HttpStatus.BAD_GATEWAY, "Resposta inesperada da Central.");
            }
            return resposta;
        } catch (ResourceAccessException e) {
            if (e.getCause() instanceof HttpTimeoutException || e.getCause() instanceof SocketTimeoutException) {
                throw falha(HttpStatus.GATEWAY_TIMEOUT, "Tempo de resposta da Central excedido.", e);
            }
            throw falha(HttpStatus.SERVICE_UNAVAILABLE, "Central indisponível.", e);
        } catch (RestClientResponseException e) {
            throw falha(statusDaCentral(e.getStatusCode().value()),
                    "A Central não pôde atender à solicitação.", e);
        } catch (RestClientException e) {
            throw falha(HttpStatus.BAD_GATEWAY, "Resposta inválida da Central.", e);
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

    private FalhaAplicacao falha(HttpStatus status, String mensagem) {
        return falha(status, mensagem, null);
    }

    private FalhaAplicacao falha(HttpStatus status, String mensagem, Throwable causa) {
        Tipo tipo = switch (status) {
            case BAD_REQUEST -> Tipo.REQUISICAO_INVALIDA;
            case FORBIDDEN -> Tipo.ACESSO_NEGADO;
            case NOT_FOUND -> Tipo.NAO_ENCONTRADO;
            case CONFLICT -> Tipo.CONFLITO;
            case UNPROCESSABLE_CONTENT -> Tipo.PARCELA_INELEGIVEL;
            case GATEWAY_TIMEOUT -> Tipo.TEMPO_ESGOTADO;
            case SERVICE_UNAVAILABLE -> Tipo.CENTRAL_INDISPONIVEL;
            default -> Tipo.RESPOSTA_INVALIDA_DA_CENTRAL;
        };
        return new FalhaAplicacao(tipo, mensagem, status.value(), causa);
    }

    private Duration esperaSolicitada(String retryAfter) {
        if (retryAfter == null) return Duration.ZERO;
        long segundos;
        try {
            segundos = Long.parseLong(retryAfter);
        } catch (NumberFormatException e) {
            try {
                Instant data = ZonedDateTime.parse(retryAfter, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
                segundos = Duration.between(Instant.now(), data).toSeconds() + 1;
            } catch (DateTimeParseException invalido) {
                return Duration.ZERO;
            }
        }
        return Duration.ofSeconds(Math.clamp(segundos, 0, Duration.ofDays(1).toSeconds()));
    }
}
