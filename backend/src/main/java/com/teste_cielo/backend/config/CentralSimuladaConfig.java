package com.teste_cielo.backend.config;

import com.teste_cielo.backend.contrato.PortabilidadeContrato.Situacao;
import com.teste_cielo.backend.service.CentralSimuladaService;
import com.teste_cielo.backend.service.porta.RepositorioCentralSimulada;
import com.teste_cielo.backend.service.porta.SerializadorSolicitacao;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "central.mock", name = "enabled", havingValue = "true")
class CentralSimuladaConfig {
    @Bean
    CentralSimuladaService centralSimuladaService(RepositorioCentralSimulada dados, SerializadorSolicitacao serializador,
            @Value("${central.mock.atraso-confirmacao-ms:5000}") long atrasoConfirmacao,
            @Value("${central.mock.resultado-portabilidade:CONFIRMADA}") Situacao resultadoPortabilidade) {
        return new CentralSimuladaService(dados, serializador, atrasoConfirmacao, resultadoPortabilidade);
    }
}
