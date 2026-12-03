package com.teste_cielo.backend.config;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.teste_cielo.backend.contrato.SessaoContrato;
import com.teste_cielo.backend.service.SessaoDemoService;

import jakarta.servlet.DispatcherType;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DefaultOAuth2AuthenticatedPrincipal;
import org.springframework.security.oauth2.server.resource.introspection.BadOpaqueTokenException;
import org.springframework.security.oauth2.server.resource.introspection.OpaqueTokenIntrospector;
import org.springframework.security.web.SecurityFilterChain;

@Configuration(proxyBeanMethods = false)
class SegurancaApi {
    @Bean
    @Profile("!central")
    SecurityFilterChain api(HttpSecurity http, OpaqueTokenIntrospector tokens,
                             ObjectProvider<SessaoDemoService> demonstracao) {
        return semSessao(http)
                .authorizeHttpRequests(acesso -> {
                    acesso.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                            .requestMatchers("/actuator/health").permitAll()
                            .requestMatchers(HttpMethod.GET, "/swagger-ui.html", "/swagger-ui/**",
                                    "/v3/api-docs", "/v3/api-docs.yaml", "/v3/api-docs/swagger-config").permitAll();
                    if (demonstracao.getIfAvailable() != null) {
                        acesso.requestMatchers(HttpMethod.GET, SessaoContrato.CAMINHO_DEMO).permitAll();
                    }
                    acesso.requestMatchers("/api/**").authenticated().anyRequest().denyAll();
                })
                .oauth2ResourceServer(servidor -> servidor.opaqueToken(token -> token.introspector(tokens)))
                .build();
    }

    @Bean
    @Profile("central")
    SecurityFilterChain centralSimulada(HttpSecurity http) {
        return semSessao(http)
                .authorizeHttpRequests(acesso -> acesso
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers("/actuator/health", "/mock/central-convenios/**").permitAll()
                        .anyRequest().denyAll())
                .build();
    }

    private HttpSecurity semSessao(HttpSecurity http) {
        return http.csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(sessao -> sessao.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
    }

    @Bean
    @Profile("!central")
    OpaqueTokenIntrospector tokens(@Value("${portabilidade.acesso.tokens:}") String configuracao,
                                  ObjectProvider<SessaoDemoService> demonstracao) {
        List<Credencial> credenciais = new ArrayList<>();
        var demo = demonstracao.getIfAvailable();
        if (demo != null) {
            demo.tokens().forEach((beneficiario, token) ->
                    credenciais.add(new Credencial(beneficiario, token.getBytes(StandardCharsets.US_ASCII))));
        } else if (!configuracao.isBlank()) {
            for (String entrada : configuracao.split(",", -1)) {
                String[] campos = entrada.strip().split(":", -1);
                if (campos.length != 2 || !campos[0].matches("[A-Za-z0-9_-]{1,64}")
                        || !campos[1].matches("[A-Za-z0-9_-]{32,128}")) {
                    throw new IllegalArgumentException("Configure portabilidade.acesso.tokens como beneficiario:token, com tokens de 32 a 128 caracteres.");
                }
                byte[] token = campos[1].getBytes(StandardCharsets.US_ASCII);
                if (credenciais.stream().anyMatch(credencial -> MessageDigest.isEqual(credencial.token(), token))) {
                    throw new IllegalArgumentException("Cada credencial deve usar um token diferente.");
                }
                credenciais.add(new Credencial(campos[0], token));
            }
        }
        return token -> {
            byte[] recebido = token.getBytes(StandardCharsets.UTF_8);
            for (Credencial credencial : credenciais) {
                if (MessageDigest.isEqual(credencial.token(), recebido)) {
                    String beneficiario = credencial.beneficiario();
                    return new DefaultOAuth2AuthenticatedPrincipal(beneficiario, Map.of("sub", beneficiario), List.of());
                }
            }
            throw new BadOpaqueTokenException("Credencial inválida.");
        };
    }

    private record Credencial(String beneficiario, byte[] token) {}
}
