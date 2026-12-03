package com.teste_cielo.backend.service;

import java.time.Duration;
import java.time.Instant;

import com.teste_cielo.backend.contrato.PortabilidadeContrato.Situacao;
import com.teste_cielo.backend.dominio.FalhaAplicacao;
import com.teste_cielo.backend.service.porta.CentralConvenios;
import com.teste_cielo.backend.service.porta.RepositorioPortabilidade.ConsultaPendente;
import com.teste_cielo.backend.service.porta.RepositorioPortabilidade;
import com.teste_cielo.backend.service.porta.SerializadorSolicitacao;

public class AcompanhamentoPortabilidade {
    private static final System.Logger LOG = System.getLogger(AcompanhamentoPortabilidade.class.getName());

    private final RepositorioPortabilidade dados;
    private final CentralConvenios central;
    private final PortabilidadeService portabilidades;
    private final SerializadorSolicitacao serializador;
    private final Duration prazoReconciliacao;
    private final Duration intervaloReconciliacao;

    public AcompanhamentoPortabilidade(RepositorioPortabilidade dados, CentralConvenios central,
                                       PortabilidadeService portabilidades, SerializadorSolicitacao serializador,
                                       Duration prazoReconciliacao, Duration intervaloReconciliacao) {
        if (!prazoReconciliacao.isPositive() || !intervaloReconciliacao.isPositive()) {
            throw new IllegalArgumentException("O prazo e o intervalo de reconciliação devem ser positivos.");
        }
        this.dados = dados;
        this.central = central;
        this.portabilidades = portabilidades;
        this.serializador = serializador;
        this.prazoReconciliacao = prazoReconciliacao;
        this.intervaloReconciliacao = intervaloReconciliacao;
    }

    public void recuperarEnvios() {
        Instant agora = Instant.now();
        Instant vencidosAte = agora.minus(prazoReconciliacao);
        for (var envio : dados.enviosPendentes(agora, vencidosAte)) {
            try {
                Instant verificacao = Instant.now();
                if (!envio.emReconciliacao() && !verificacao.isBefore(envio.registradaEm().plus(prazoReconciliacao))) {
                    dados.reconciliarEnvio(envio.chave(), verificacao.plus(intervaloReconciliacao));
                } else {
                    portabilidades.recuperar(envio, intervaloReconciliacao);
                }
            } catch (RuntimeException e) {
                LOG.log(System.Logger.Level.ERROR,
                        "Não foi possível persistir a tentativa de envio da operação " + envio.chave() + ".", e);
            }
        }
    }

    public void consultarPendentes() {
        Instant agora = Instant.now();
        for (ConsultaPendente operacao : dados.pendentes(agora, agora.minus(prazoReconciliacao))) {
            try {
                consultar(operacao);
            } catch (RuntimeException e) {
                LOG.log(System.Logger.Level.ERROR,
                        "Não foi possível persistir a consulta do protocolo " + operacao.protocolo() + ".", e);
            }
        }
    }

    private void consultar(ConsultaPendente operacao) {
        Instant agora = Instant.now();
        if (!operacao.emReconciliacao() && !agora.isBefore(operacao.protocoloRecebidoEm().plus(prazoReconciliacao))) {
            dados.encaminharParaReconciliacao(operacao, agora.plus(intervaloReconciliacao));
            return;
        }

        CentralConvenios.Consulta consulta;
        try {
            consulta = central.consultarPortabilidade(operacao.protocolo());
        } catch (FalhaAplicacao e) {
            reagendar(operacao, Duration.ZERO,
                    "Falha na consulta à Central (HTTP " + e.codigoIntegracao() + "). Nova tentativa agendada.");
            return;
        }

        var resultado = consulta.resultado();
        if (resultado.status() == Situacao.PENDENTE) {
            reagendar(operacao, consulta.esperarAntesDeConsultar(), null);
        } else {
            dados.finalizar(operacao, resultado, serializador.desserializar(operacao.solicitacao()));
        }
    }

    private void reagendar(ConsultaPendente operacao, Duration esperaDaCentral, String falha) {
        Duration intervalo = operacao.emReconciliacao() ? intervaloReconciliacao
                : Duration.ofSeconds(Math.min(60, 2L << Math.min(operacao.tentativas(), 5)));
        Duration espera = intervalo.compareTo(esperaDaCentral) >= 0 ? intervalo : esperaDaCentral;
        dados.reagendar(operacao, Instant.now().plus(espera), operacao.emReconciliacao() ? null : falha);
    }
}
