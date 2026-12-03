package com.teste_cielo.backend.service;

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

    public AcompanhamentoPortabilidade(RepositorioPortabilidade dados, CentralConvenios central,
                                       PortabilidadeService portabilidades, SerializadorSolicitacao serializador) {
        this.dados = dados;
        this.central = central;
        this.portabilidades = portabilidades;
        this.serializador = serializador;
    }

    public void recuperarEnvios() {
        for (var envio : dados.enviosPendentes(Instant.now())) {
            try {
                portabilidades.recuperar(envio);
            } catch (RuntimeException e) {
                LOG.log(System.Logger.Level.ERROR,
                        "Não foi possível persistir a tentativa de envio da operação " + envio.chave() + ".", e);
            }
        }
    }

    public void consultarPendentes() {
        for (ConsultaPendente operacao : dados.pendentes(Instant.now())) {
            try {
                consultar(operacao);
            } catch (RuntimeException e) {
                LOG.log(System.Logger.Level.ERROR,
                        "Não foi possível persistir a consulta do protocolo " + operacao.protocolo() + ".", e);
            }
        }
    }

    private void consultar(ConsultaPendente operacao) {
        long backoff = Math.min(60, 2L << Math.min(operacao.tentativas(), 5));
        CentralConvenios.Consulta consulta;
        try {
            consulta = central.consultarPortabilidade(operacao.protocolo());
        } catch (FalhaAplicacao e) {
            dados.reagendar(operacao, Instant.now().plusSeconds(backoff),
                    "Falha na consulta à Central (HTTP " + e.codigoIntegracao() + "). Nova tentativa agendada.");
            return;
        }

        var resultado = consulta.resultado();
        if (resultado.status() == Situacao.PENDENTE) {
            Instant agora = Instant.now();
            dados.reagendar(operacao, agora.plusSeconds(Math.max(backoff, consulta.esperarAntesDeConsultar().toSeconds())), null);
        } else {
            dados.finalizar(operacao, resultado, serializador.desserializar(operacao.solicitacao()));
        }
    }
}
