package com.teste_cielo.backend.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.teste_cielo.backend.contrato.AgendaContrato.Autorizacao;
import com.teste_cielo.backend.contrato.AgendaContrato.AutorizacaoRegistrada;
import com.teste_cielo.backend.contrato.AgendaContrato.Parcela;
import com.teste_cielo.backend.contrato.AgendaContrato.SolicitacaoOptIn;
import com.teste_cielo.backend.contrato.AgendaContrato.StatusParcela;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.Recibo;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.Situacao;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.Solicitacao;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.StatusCentral;
import com.teste_cielo.backend.dominio.FalhaAplicacao.Tipo;
import com.teste_cielo.backend.dominio.FalhaAplicacao;
import com.teste_cielo.backend.dominio.RegrasPortabilidade;
import com.teste_cielo.backend.service.porta.RepositorioCentralSimulada;
import com.teste_cielo.backend.service.porta.SerializadorSolicitacao;

public class CentralSimuladaService {
    private static final Map<String, Map<String, List<ParcelaExemplo>>> AGENDA_DEMO = Map.of(
            "BEN-001", Map.of(
                    "CONV-A", List.of(
                            new ParcelaExemplo("P-101", new BigDecimal("180.00"), 30, StatusParcela.ABERTA),
                            new ParcelaExemplo("P-102", new BigDecimal("180.00"), 60, StatusParcela.ABERTA),
                            new ParcelaExemplo("P-104", new BigDecimal("95.00"), 90, StatusParcela.PORTADA)),
                    "CONV-B", List.of(
                            new ParcelaExemplo("P-103", new BigDecimal("95.00"), 45, StatusParcela.ABERTA))),
            "BEN-002", Map.of("CONV-A", List.of(
                    new ParcelaExemplo("P-201", new BigDecimal("120.00"), 20, StatusParcela.ABERTA),
                    new ParcelaExemplo("P-202", new BigDecimal("155.50"), 50, StatusParcela.ABERTA),
                    new ParcelaExemplo("P-203", new BigDecimal("80.00"), 80, StatusParcela.PORTADA))));

    private final RepositorioCentralSimulada dados;
    private final SerializadorSolicitacao serializador;
    private final long atrasoConfirmacao;
    private final Situacao resultadoPortabilidade;

    public CentralSimuladaService(RepositorioCentralSimulada dados, SerializadorSolicitacao serializador,
                                  long atrasoConfirmacao, Situacao resultadoPortabilidade) {
        if (atrasoConfirmacao < 0) {
            throw new IllegalArgumentException("O atraso deve ser não negativo.");
        }
        if (resultadoPortabilidade == Situacao.PENDENTE) {
            throw new IllegalArgumentException("Configure CONFIRMADA ou REJEITADA para o resultado da portabilidade.");
        }
        this.dados = dados;
        this.serializador = serializador;
        this.atrasoConfirmacao = atrasoConfirmacao;
        this.resultadoPortabilidade = resultadoPortabilidade;
    }

    public RegistroPortabilidade registrarPortabilidade(UUID chave, Solicitacao solicitacao) {
        Solicitacao pedido = RegrasPortabilidade.normalizar(solicitacao);
        String hash = RegrasPortabilidade.hash(serializador.serializar(pedido));
        var registro = dados.consultarRegistro(chave);
        boolean gravada = false;
        if (registro.isEmpty()) {
            RegrasPortabilidade.exigirParcelasElegiveis(consultarParcelas(pedido.beneficiarioId(), pedido.convenioId()), pedido);
            Instant agora = Instant.now();
            gravada = dados.registrarComChave(chave, hash, UUID.randomUUID(), agora,
                    agora.plusMillis(atrasoConfirmacao), resultadoPortabilidade);
            registro = dados.consultarRegistro(chave);
        }
        var aceita = registro.orElseThrow();
        if (!aceita.hash().equals(hash)) {
            throw new FalhaAplicacao(Tipo.CONFLITO, "A chave já foi usada para outra solicitação.");
        }
        return new RegistroPortabilidade(new Recibo(aceita.protocolo()), gravada);
    }

    public StatusCentral consultarPortabilidade(UUID protocolo) {
        Situacao status = consultarStatus(protocolo)
                .orElseThrow(() -> new FalhaAplicacao(Tipo.NAO_ENCONTRADO, "Protocolo desconhecido."));
        String motivo = status == Situacao.REJEITADA ? "Rejeição configurada na Central simulada." : null;
        return new StatusCentral(status, motivo);
    }

    public AutorizacaoRegistrada autorizar(SolicitacaoOptIn solicitacao) {
        if (solicitacao == null) {
            throw new FalhaAplicacao(Tipo.REQUISICAO_INVALIDA, "Informe a solicitação.");
        }
        String beneficiario = solicitacao.beneficiarioId();
        String convenio = solicitacao.convenioId();
        buscarParcelasDemo(beneficiario, convenio);

        UUID id = UUID.randomUUID();
        boolean criada = dados.registrarAutorizacao(id, beneficiario, convenio);
        UUID autorizadoId = criada ? id : exigirAutorizacao(beneficiario, convenio);
        return new AutorizacaoRegistrada(new Autorizacao(autorizadoId, beneficiario, convenio), criada);
    }

    public UUID registrarDiagnostico(boolean rejeitada) {
        UUID protocolo = UUID.randomUUID();
        Situacao statusFinal = rejeitada ? Situacao.REJEITADA : Situacao.CONFIRMADA;
        Instant criadaEm = Instant.now();
        dados.registrar(protocolo, criadaEm, criadaEm.plusMillis(atrasoConfirmacao), statusFinal);
        return protocolo;
    }

    public Optional<Situacao> consultarStatus(UUID protocolo) {
        return dados.consultarStatus(protocolo, Instant.now());
    }

    public List<Parcela> consultarParcelas(String beneficiarioId, String convenioId) {
        var parcelas = buscarParcelasDemo(beneficiarioId, convenioId);
        exigirAutorizacao(beneficiarioId, convenioId);
        LocalDate hoje = LocalDate.now();
        return parcelas.stream()
                .map(p -> new Parcela(p.id(), convenioId, p.valor(), hoje.plusDays(p.dias()), p.status()))
                .toList();
    }

    private UUID exigirAutorizacao(String beneficiario, String convenio) {
        return dados.consultarAutorizacao(beneficiario, convenio)
                .orElseThrow(() -> new FalhaAplicacao(Tipo.ACESSO_NEGADO, "Autorização necessária."));
    }

    private List<ParcelaExemplo> buscarParcelasDemo(String beneficiarioId, String convenioId) {
        if (beneficiarioId == null || beneficiarioId.isBlank() || convenioId == null || convenioId.isBlank()) {
            throw new FalhaAplicacao(Tipo.REQUISICAO_INVALIDA, "Informe o beneficiário e o convênio.");
        }
        var convenios = AGENDA_DEMO.get(beneficiarioId);
        if (convenios == null || !convenios.containsKey(convenioId)) {
            throw new FalhaAplicacao(Tipo.NAO_ENCONTRADO, "Beneficiário ou convênio ausente na demonstração.");
        }
        return convenios.get(convenioId);
    }

    private record ParcelaExemplo(String id, BigDecimal valor, int dias, StatusParcela status) {}

    public record RegistroPortabilidade(Recibo recibo, boolean gravada) {}
}
