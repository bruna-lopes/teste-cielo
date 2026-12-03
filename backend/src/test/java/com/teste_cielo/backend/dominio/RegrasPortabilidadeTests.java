package com.teste_cielo.backend.dominio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import com.teste_cielo.backend.contrato.AgendaContrato.Parcela;
import com.teste_cielo.backend.contrato.AgendaContrato.StatusParcela;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.ContaRecebimento;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.Solicitacao;
import com.teste_cielo.backend.dominio.FalhaAplicacao.Tipo;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class RegrasPortabilidadeTests {
    private static final ContaRecebimento CONTA = new ContaRecebimento("001", "1234-X", "56789-0");
    private static final List<String> PARCELAS = List.of("P-101", "P-102");

    @ParameterizedTest(name = "{0}")
    @MethodSource("solicitacoesInvalidas")
    void rejeitaSolicitacaoInvalida(String caso, Solicitacao solicitacao) {
        assertThatThrownBy(() -> RegrasPortabilidade.normalizar(solicitacao))
                .isInstanceOfSatisfying(FalhaAplicacao.class,
                        falha -> assertThat(falha.tipo()).isEqualTo(Tipo.REQUISICAO_INVALIDA));
    }

    static Stream<Arguments> solicitacoesInvalidas() {
        return Stream.of(
                Arguments.of("pedido ausente", null),
                Arguments.of("beneficiário ausente", new Solicitacao(null, "CONV-A", PARCELAS, "CREDOR", CONTA)),
                Arguments.of("convênio inválido", new Solicitacao("BEN-001", "CONV A", PARCELAS, "CREDOR", CONTA)),
                Arguments.of("credor acima de 64 caracteres", new Solicitacao("BEN-001", "CONV-A", PARCELAS, "C".repeat(65), CONTA)),
                Arguments.of("lista ausente", pedido(null, CONTA)),
                Arguments.of("lista vazia", pedido(List.of(), CONTA)),
                Arguments.of("mais de 100 parcelas", pedido(parcelasNumeradas(101), CONTA)),
                Arguments.of("parcela com identificador inválido", pedido(List.of("P 101"), CONTA)),
                Arguments.of("parcela duplicada", pedido(List.of("P-101", "P-101"), CONTA)),
                Arguments.of("conta ausente", pedido(PARCELAS, null)),
                Arguments.of("código de banco curto", pedido(PARCELAS, new ContaRecebimento("01", "1234", "56789-0"))),
                Arguments.of("dígito da agência inválido", pedido(PARCELAS, new ContaRecebimento("001", "1234-W", "56789-0"))),
                Arguments.of("conta acima de 16 dígitos", pedido(PARCELAS, new ContaRecebimento("001", "1234", "1".repeat(17))))
        );
    }

    @Test
    void aceitaLimiteDeParcelasEOrdenaSemAlterarPedidoOriginal() {
        var original = pedido(parcelasNumeradas(100).reversed(), CONTA);

        var normalizado = RegrasPortabilidade.normalizar(original);

        assertThat(normalizado).isEqualTo(pedido(parcelasNumeradas(100).stream().sorted().toList(), CONTA));
        assertThat(original.parcelas().getFirst()).isEqualTo("P-100");
    }

    @Test
    void rejeitaParcelaAbertaQuandoPertenceAOutroConvenio() {
        var agenda = List.of(
                new Parcela("P-101", "CONV-A", new BigDecimal("180.00"), LocalDate.of(2026, 12, 20), StatusParcela.ABERTA),
                new Parcela("P-102", "CONV-B", new BigDecimal("95.00"), LocalDate.of(2026, 12, 20), StatusParcela.ABERTA));

        RegrasPortabilidade.exigirParcelasElegiveis(agenda, pedido(List.of("P-101"), CONTA));
        assertThatThrownBy(() -> RegrasPortabilidade.exigirParcelasElegiveis(agenda, pedido(PARCELAS, CONTA)))
                .isInstanceOfSatisfying(FalhaAplicacao.class,
                        falha -> assertThat(falha.tipo()).isEqualTo(Tipo.PARCELA_INELEGIVEL));
    }

    private static Solicitacao pedido(List<String> parcelas, ContaRecebimento conta) {
        return new Solicitacao("BEN-001", "CONV-A", parcelas, "CREDOR", conta);
    }

    private static List<String> parcelasNumeradas(int quantidade) {
        return IntStream.rangeClosed(1, quantidade).mapToObj(numero -> "P-" + numero).toList();
    }
}
