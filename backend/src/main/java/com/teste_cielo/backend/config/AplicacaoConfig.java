package com.teste_cielo.backend.config;

import com.teste_cielo.backend.service.AcompanhamentoPortabilidade;
import com.teste_cielo.backend.service.AgendaService;
import com.teste_cielo.backend.service.PortabilidadeService;
import com.teste_cielo.backend.service.SessaoDemoService;
import com.teste_cielo.backend.service.porta.CentralConvenios;
import com.teste_cielo.backend.service.porta.RepositorioPortabilidade;
import com.teste_cielo.backend.service.porta.SerializadorSolicitacao;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

@Configuration(proxyBeanMethods = false)
@Profile("!central")
class AplicacaoConfig {
    @Bean
    AgendaService agendaService(CentralConvenios central, RepositorioPortabilidade dados) {
        return new AgendaService(central, dados);
    }

    @Bean
    PortabilidadeService portabilidadeService(RepositorioPortabilidade dados, CentralConvenios central,
                                               SerializadorSolicitacao serializador) {
        return new PortabilidadeService(dados, central, serializador);
    }

    @Bean
    AcompanhamentoPortabilidade acompanhamentoPortabilidade(RepositorioPortabilidade dados, CentralConvenios central,
            PortabilidadeService portabilidades, SerializadorSolicitacao serializador) {
        return new AcompanhamentoPortabilidade(dados, central, portabilidades, serializador);
    }

    @Bean
    @Profile("demo")
    SessaoDemoService sessaoDemoService() {
        return new SessaoDemoService();
    }
}
