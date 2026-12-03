package com.teste_cielo.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.teste_cielo.backend.contrato.AgendaContrato.SolicitacaoOptIn;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.ContaRecebimento;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.Situacao;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.Solicitacao;
import com.teste_cielo.backend.dominio.FalhaAplicacao;
import com.teste_cielo.backend.dominio.FalhaAplicacao.Tipo;
import com.teste_cielo.backend.dominio.RegrasPortabilidade;
import com.teste_cielo.backend.infra.central.SolicitacaoJson;
import com.teste_cielo.backend.service.porta.RepositorioCentralSimulada;
import com.teste_cielo.backend.service.porta.RepositorioCentralSimulada.Registro;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

class CentralSimuladaServiceTests {
    private final RepositorioCentralSimulada repositorio = mock(RepositorioCentralSimulada.class);
    private final SolicitacaoJson json = new SolicitacaoJson(new JsonMapper());
    private final CentralSimuladaService central = new CentralSimuladaService(repositorio, json, 5000, Situacao.CONFIRMADA);

    @ParameterizedTest
    @CsvSource({", CONV-A, REQUISICAO_INVALIDA", "' ', CONV-A, REQUISICAO_INVALIDA",
            "BEN-001, , REQUISICAO_INVALIDA", "BEN-001, ' ', REQUISICAO_INVALIDA",
            "BEN-999, CONV-A, NAO_ENCONTRADO", "BEN-002, CONV-B, NAO_ENCONTRADO"})
    void recusaAutorizacaoSemBeneficiarioEConvenioValidos(String beneficiario, String convenio, Tipo tipo) {
        assertThatThrownBy(() -> central.autorizar(new SolicitacaoOptIn(beneficiario, convenio)))
                .isInstanceOfSatisfying(FalhaAplicacao.class, falha -> assertThat(falha.tipo()).isEqualTo(tipo));
        verifyNoInteractions(repositorio);
    }

    @Test
    void recusaAutorizacaoSemSolicitacao() {
        assertThatThrownBy(() -> central.autorizar(null))
                .isInstanceOfSatisfying(FalhaAplicacao.class,
                        falha -> assertThat(falha.tipo()).isEqualTo(Tipo.REQUISICAO_INVALIDA));
        verifyNoInteractions(repositorio);
    }

    @Test
    void recusaReusoDaChaveParaParcelasDiferentes() {
        UUID chave = UUID.randomUUID();
        var anterior = new Registro(UUID.randomUUID(), RegrasPortabilidade.hash(json.serializar(pedido("P-101"))));
        when(repositorio.consultarRegistro(chave)).thenReturn(Optional.of(anterior));

        assertThatThrownBy(() -> central.registrarPortabilidade(chave, pedido("P-102")))
                .isInstanceOfSatisfying(FalhaAplicacao.class,
                        falha -> assertThat(falha.tipo()).isEqualTo(Tipo.CONFLITO));
    }

    @ParameterizedTest
    @CsvSource({"false, CONFIRMADA", "true, REJEITADA"})
    void registraDiagnosticoComResultadoEAtrasoConfigurados(boolean rejeitada, Situacao esperada) {
        var instantes = ArgumentCaptor.forClass(Instant.class);

        UUID protocolo = central.registrarDiagnostico(rejeitada);

        verify(repositorio).registrar(eq(protocolo), instantes.capture(), instantes.capture(), eq(esperada));
        var valores = instantes.getAllValues();
        assertThat(Duration.between(valores.getFirst(), valores.getLast())).isEqualTo(Duration.ofSeconds(5));
    }

    private static Solicitacao pedido(String parcela) {
        return new Solicitacao("BEN-001", "CONV-A", List.of(parcela), "CREDOR",
                new ContaRecebimento("001", "1234", "56789-0"));
    }
}
