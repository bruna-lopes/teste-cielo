package com.teste_cielo.backend.infra.agendamento;

import com.teste_cielo.backend.service.AcompanhamentoPortabilidade;

import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Profile("!central")
class AcompanhamentoAgendado {
    private final AcompanhamentoPortabilidade acompanhamento;

    AcompanhamentoAgendado(AcompanhamentoPortabilidade acompanhamento) {
        this.acompanhamento = acompanhamento;
    }

    @Scheduled(fixedDelayString = "${portabilidade.envio.tick-ms:1000}")
    void recuperarEnvios() {
        acompanhamento.recuperarEnvios();
    }

    @Scheduled(fixedDelayString = "${portabilidade.poll.tick-ms:1000}")
    void consultarPendentes() {
        acompanhamento.consultarPendentes();
    }
}
