package com.teste_cielo.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.teste_cielo.backend.contrato.AgendaContrato.Parcela;
import com.teste_cielo.backend.contrato.AgendaContrato.SolicitacaoOptIn;
import com.teste_cielo.backend.contrato.AgendaContrato.StatusParcela;
import com.teste_cielo.backend.contrato.CentralHttpContrato;
import com.teste_cielo.backend.contrato.DiagnosticoCentralContrato.Falha;
import com.teste_cielo.backend.contrato.DiagnosticoCentralContrato.Resultado;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.ContaRecebimento;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.Recibo;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.Situacao;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.Solicitacao;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.StatusCentral;
import com.teste_cielo.backend.controller.CentralAgendaMockController;
import com.teste_cielo.backend.controller.CentralConveniosMockController;
import com.teste_cielo.backend.dominio.FalhaAplicacao;
import com.teste_cielo.backend.dominio.FalhaAplicacao.Tipo;
import com.teste_cielo.backend.infra.central.AssinaturaCentral;
import com.teste_cielo.backend.service.AcompanhamentoPortabilidade;
import com.teste_cielo.backend.service.PortabilidadeService;
import com.teste_cielo.backend.service.porta.CentralConvenios;
import com.teste_cielo.backend.service.porta.RepositorioPortabilidade;
import com.teste_cielo.backend.service.porta.SerializadorSolicitacao;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
		"central.mock.enabled=true",
		"central.mock.atraso-confirmacao-ms=0"
})
@DirtiesContext
class BackendApplicationTests {

	@TempDir
	static Path diretorioBanco;

	@DynamicPropertySource
	static void configurarBanco(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", () -> "jdbc:sqlite:" + diretorioBanco.resolve("teste.db"));
	}

	@Autowired
	private CentralConveniosMockController central;

	@Autowired
	private CentralAgendaMockController agenda;

	@Autowired
	private JdbcClient jdbc;

	@Autowired
	private AssinaturaCentral hmac;

	@Autowired
	private ObjectMapper json;

	@Autowired
	private RepositorioPortabilidade dados;

	@Autowired
	private SerializadorSolicitacao serializador;

	@Test
	void contextLoads() {
	}

	@Test
	void disponibilizaEnviosPreexistentesAoMigrarDaVersaoQuatro(@TempDir Path pasta) throws SQLException {
		String url = "jdbc:sqlite:" + pasta.resolve("versao-quatro.db");
		Flyway.configure().dataSource(url, "", "").target("4").load().migrate();
		try (var conexao = DriverManager.getConnection(url); var sql = conexao.createStatement()) {
			sql.executeUpdate("""
					INSERT INTO solicitacoes_portabilidade (chave_idempotencia, hash_solicitacao, solicitacao_json)
					VALUES ('chave-anterior', 'hash', '{"beneficiarioId":"BEN-001"}')
					""");
			sql.executeUpdate("""
					INSERT INTO solicitacoes_portabilidade
					(chave_idempotencia, hash_solicitacao, solicitacao_json, protocolo, status, proxima_consulta_em)
					VALUES ('chave-pendente', 'hash', '{}', 'protocolo', 'PENDENTE', 0)
					""");
			sql.executeUpdate("""
					INSERT INTO eventos_portabilidade (chave_idempotencia, ocorrido_em, tipo, detalhe)
					VALUES ('chave-pendente', 1234, 'PROTOCOLO_RECEBIDO', 'Recibo de versão anterior.')
					""");
			sql.executeUpdate("""
					INSERT INTO eventos_portabilidade (chave_idempotencia, ocorrido_em, tipo, detalhe)
					VALUES ('chave-anterior', 4321, 'SOLICITADA', 'Solicitação de versão anterior.')
					""");
		}
		Flyway.configure().dataSource(url, "", "").load().migrate();
		try (var conexao = DriverManager.getConnection(url); var sql = conexao.createStatement();
				var envio = sql.executeQuery("""
							SELECT status, proximo_envio_em, tentativas_envio, registrada_em FROM solicitacoes_portabilidade
						WHERE chave_idempotencia = 'chave-anterior'
						""")) {
			assertThat(envio.next()).isTrue();
			assertThat(envio.getString("status")).isEqualTo("ENVIANDO");
			assertThat(envio.getObject("proximo_envio_em")).isEqualTo(0);
			assertThat(envio.getInt("tentativas_envio")).isZero();
			assertThat(envio.getLong("registrada_em")).isEqualTo(4321);
		}
		try (var conexao = DriverManager.getConnection(url); var sql = conexao.createStatement();
				var pendente = sql.executeQuery("""
						SELECT status, protocolo_recebido_em FROM solicitacoes_portabilidade
						WHERE chave_idempotencia = 'chave-pendente'
						""")) {
			assertThat(pendente.next()).isTrue();
			assertThat(pendente.getString("status")).isEqualTo("PENDENTE");
			assertThat(pendente.getLong("protocolo_recebido_em")).isEqualTo(1234);
		}
	}

	@Test
	void retomaApenasAReconciliacaoIniciadaAntesDoProtocoloAoMigrarDaVersaoOito(@TempDir Path pasta) throws SQLException {
		String url = "jdbc:sqlite:" + pasta.resolve("versao-oito.db");
		Flyway.configure().dataSource(url, "", "").target("8").load().migrate();
		try (var conexao = DriverManager.getConnection(url); var sql = conexao.createStatement()) {
			sql.executeUpdate("""
					INSERT INTO solicitacoes_portabilidade (chave_idempotencia, hash_solicitacao, solicitacao_json,
					    protocolo, status, protocolo_recebido_em, proxima_consulta_em, tentativas)
					VALUES ('recuperada', 'hash', '{}', 'protocolo-1', 'EM_RECONCILIACAO', 100, 200, 1),
					       ('vencida', 'hash', '{}', 'protocolo-2', 'EM_RECONCILIACAO', 100, 200, 1)
					""");
			sql.executeUpdate("""
					INSERT INTO eventos_portabilidade (chave_idempotencia, ocorrido_em, tipo, detalhe)
					VALUES ('recuperada', 90, 'EM_RECONCILIACAO', 'Prazo de envio encerrado.'),
					       ('recuperada', 100, 'PROTOCOLO_RECEBIDO', 'Recibo recuperado.'),
					       ('vencida', 100, 'PROTOCOLO_RECEBIDO', 'Recibo recebido.'),
					       ('vencida', 190, 'EM_RECONCILIACAO', 'Prazo de consulta encerrado.')
					""");
		}
		Flyway.configure().dataSource(url, "", "").load().migrate();
		try (var conexao = DriverManager.getConnection(url); var sql = conexao.createStatement();
				var operacoes = sql.executeQuery("""
						SELECT status, protocolo_recebido_em, proxima_consulta_em, tentativas
						FROM solicitacoes_portabilidade ORDER BY chave_idempotencia
						""")) {
			assertThat(operacoes.next()).isTrue();
			assertThat(operacoes.getString("status")).isEqualTo("PENDENTE");
			assertThat(operacoes.getLong("protocolo_recebido_em")).isEqualTo(100);
			assertThat(operacoes.getLong("proxima_consulta_em")).isZero();
			assertThat(operacoes.getInt("tentativas")).isZero();
			assertThat(operacoes.next()).isTrue();
			assertThat(operacoes.getString("status")).isEqualTo("EM_RECONCILIACAO");
			assertThat(operacoes.getLong("proxima_consulta_em")).isEqualTo(200);
			assertThat(operacoes.getInt("tentativas")).isEqualTo(1);
		}
	}

	@Transactional
	@ParameterizedTest
	@EnumSource(value = Situacao.class, names = {"CONFIRMADA", "REJEITADA"})
	void mantemParcelaReservadaEmReconciliacaoAteResultadoDefinitivo(Situacao resultado) {
		UUID chave = UUID.randomUUID();
		UUID protocolo = UUID.randomUUID();
		var pedido = new Solicitacao("BEN-002", "CONV-A", List.of("P-201"), "CREDOR-DEMO",
				new ContaRecebimento("001", "1234", "56789-0"));
		dados.registrar(chave, "hash-teste", json.writeValueAsString(pedido), pedido, Instant.now());
		dados.aceitar(chave, protocolo);

		var centralTeste = mock(CentralConvenios.class);
		String motivo = resultado == Situacao.REJEITADA ? "Rejeição confirmada pela Central." : null;
		when(centralTeste.consultarPortabilidade(protocolo))
				.thenThrow(new FalhaAplicacao(Tipo.NAO_ENCONTRADO, "Protocolo desconhecido.", 404, null))
				.thenThrow(new FalhaAplicacao(Tipo.NAO_ENCONTRADO, "Protocolo desconhecido.", 404, null))
				.thenReturn(new CentralConvenios.Consulta(new StatusCentral(resultado, motivo), Duration.ZERO));
		var prazo = Duration.ofMinutes(15);
		var acompanhamento = new AcompanhamentoPortabilidade(dados, centralTeste,
				new PortabilidadeService(dados, centralTeste, serializador), serializador, prazo, prazo);

		acompanhamento.consultarPendentes();
		assertThat(dados.detalhar(chave, "BEN-002").orElseThrow().status()).isEqualTo("PENDENTE");
		jdbc.sql("""
				UPDATE solicitacoes_portabilidade SET protocolo_recebido_em = :recebido, proxima_consulta_em = :proxima
				WHERE chave_idempotencia = :chave
				""").param("recebido", Instant.now().minus(prazo).toEpochMilli())
				.param("proxima", Instant.now().plus(Duration.ofHours(1)).toEpochMilli())
				.param("chave", chave.toString()).update();

		acompanhamento.consultarPendentes();
		assertThat(dados.listar("BEN-002", "CONV-A", Long.MAX_VALUE, 10).operacoes()).singleElement().satisfies(resumo -> {
			assertThat(resumo.status()).isEqualTo("EM_RECONCILIACAO");
			assertThat(resumo.protocolo()).isEqualTo(protocolo.toString());
		});
		assertThat(dados.situacoesDasParcelas("BEN-002", "CONV-A")).containsEntry("P-201", StatusParcela.EM_PORTABILIDADE);

		// Mesmo com outra falha, a reconciliação mantém a reserva e não duplica eventos.
		tornarConsultaElegivel(chave);
		acompanhamento.consultarPendentes();
		var emReconciliacao = dados.detalhar(chave, "BEN-002").orElseThrow();
		assertThat(emReconciliacao.status()).isEqualTo("EM_RECONCILIACAO");
		assertThat(emReconciliacao.eventos()).extracting(evento -> evento.tipo())
				.containsExactly("SOLICITADA", "PROTOCOLO_RECEBIDO", "FALHA_NA_CONSULTA", "EM_RECONCILIACAO");

		tornarConsultaElegivel(chave);
		acompanhamento.consultarPendentes();
		assertThat(dados.detalhar(chave, "BEN-002").orElseThrow().status()).isEqualTo(resultado.name());
		var situacoes = dados.situacoesDasParcelas("BEN-002", "CONV-A");
		if (resultado == Situacao.REJEITADA) {
			assertThat(situacoes).doesNotContainKey("P-201");
		} else {
			assertThat(situacoes).containsEntry("P-201", StatusParcela.PORTADA);
		}
	}

	@Test
	@Transactional
	void reconciliaEnvioSemReciboERecuperaProtocoloComAMesmaChave() {
		UUID chave = UUID.randomUUID();
		UUID protocolo = UUID.randomUUID();
		var pedido = new Solicitacao("BEN-002", "CONV-A", List.of("P-201"), "CREDOR-DEMO",
				new ContaRecebimento("001", "1234", "56789-0"));
		byte[] corpo = serializador.serializar(pedido);
		var centralTeste = mock(CentralConvenios.class);
		when(centralTeste.consultarAgenda("BEN-002", "CONV-A")).thenReturn(List.of(
				new Parcela("P-201", "CONV-A", BigDecimal.TEN, LocalDate.now().plusDays(1), StatusParcela.ABERTA)));
		when(centralTeste.enviar(chave, corpo))
				.thenThrow(new FalhaAplicacao(Tipo.CENTRAL_INDISPONIVEL, "Central indisponível.", 503, null))
				.thenThrow(new FalhaAplicacao(Tipo.RESPOSTA_INVALIDA_DA_CENTRAL, "Recibo inválido.", 502, null))
				.thenReturn(new Recibo(protocolo));
		when(centralTeste.consultarPortabilidade(protocolo))
				.thenReturn(new CentralConvenios.Consulta(new StatusCentral(Situacao.PENDENTE, null), Duration.ZERO))
				.thenReturn(new CentralConvenios.Consulta(new StatusCentral(Situacao.CONFIRMADA, null), Duration.ZERO));
		var servico = new PortabilidadeService(dados, centralTeste, serializador);
		var prazo = Duration.ofMinutes(15);
		var acompanhamento = new AcompanhamentoPortabilidade(dados, centralTeste, servico, serializador, prazo, prazo);

		assertThatThrownBy(() -> servico.registrar(chave, pedido, "BEN-002")).isInstanceOf(FalhaAplicacao.class);
		assertThat(dados.detalhar(chave, "BEN-002").orElseThrow().status()).isEqualTo("ENVIANDO");
		jdbc.sql("""
				UPDATE solicitacoes_portabilidade SET registrada_em = :registro, proximo_envio_em = :proximo
				WHERE chave_idempotencia = :chave
				""").param("chave", chave.toString()).param("registro", Instant.now().minus(prazo).toEpochMilli())
				.param("proximo", Instant.now().plusSeconds(60).toEpochMilli()).update();

		acompanhamento.recuperarEnvios();
		acompanhamento.consultarPendentes();
		assertThat(dados.detalhar(chave, "BEN-002").orElseThrow()).satisfies(operacao -> {
			assertThat(operacao.status()).isEqualTo("EM_RECONCILIACAO");
			assertThat(operacao.protocolo()).isNull();
		});
		assertThat(dados.situacoesDasParcelas("BEN-002", "CONV-A")).containsEntry("P-201", StatusParcela.EM_PORTABILIDADE);
		verify(centralTeste).consultarAgenda("BEN-002", "CONV-A");
		verify(centralTeste).enviar(chave, corpo);
		verifyNoMoreInteractions(centralTeste);

		tornarEnvioElegivel(chave);
		long proximoMinimo = Instant.now().plus(prazo).toEpochMilli();
		acompanhamento.recuperarEnvios();
		acompanhamento.recuperarEnvios();
		verify(centralTeste, times(2)).enviar(chave, corpo);
		assertThat(jdbc.sql("SELECT proximo_envio_em FROM solicitacoes_portabilidade WHERE chave_idempotencia = :chave")
				.param("chave", chave.toString()).query(Long.class).single()).isGreaterThanOrEqualTo(proximoMinimo);
		assertThat(dados.situacoesDasParcelas("BEN-002", "CONV-A")).containsEntry("P-201", StatusParcela.EM_PORTABILIDADE);

		tornarEnvioElegivel(chave);
		acompanhamento.recuperarEnvios();
		assertThat(servico.registrar(chave, pedido, "BEN-002").protocolo()).isEqualTo(protocolo);
		assertThat(dados.detalhar(chave, "BEN-002").orElseThrow().status()).isEqualTo("PENDENTE");
		Instant antesDaConsulta = Instant.now();
		acompanhamento.consultarPendentes();
		verify(centralTeste, times(3)).enviar(chave, corpo);
		verify(centralTeste).consultarPortabilidade(protocolo);
		assertThat(dados.detalhar(chave, "BEN-002").orElseThrow().status()).isEqualTo("PENDENTE");
		assertThat(jdbc.sql("SELECT proxima_consulta_em FROM solicitacoes_portabilidade WHERE chave_idempotencia = :chave")
				.param("chave", chave.toString()).query(Long.class).single())
				.isBetween(antesDaConsulta.plusSeconds(2).toEpochMilli(), Instant.now().plusSeconds(2).toEpochMilli());

		tornarConsultaElegivel(chave);
		acompanhamento.consultarPendentes();
		assertThat(dados.detalhar(chave, "BEN-002").orElseThrow().status()).isEqualTo("CONFIRMADA");
		assertThat(dados.detalhar(chave, "BEN-002").orElseThrow().eventos()).extracting(evento -> evento.tipo())
				.containsExactly("SOLICITADA", "FALHA_NO_ENVIO", "EM_RECONCILIACAO", "PROTOCOLO_RECEBIDO",
						"CONFIRMADA", "CONTA_ATUALIZADA");
		assertThat(dados.situacoesDasParcelas("BEN-002", "CONV-A")).containsEntry("P-201", StatusParcela.PORTADA);
	}

	private void tornarEnvioElegivel(UUID chave) {
		jdbc.sql("UPDATE solicitacoes_portabilidade SET proximo_envio_em = 0 WHERE chave_idempotencia = :chave")
				.param("chave", chave.toString()).update();
	}

	@Test
	@Transactional
	void paginaPorBeneficiarioEObservaOperacaoForaDaPagina() {
		var conta = new ContaRecebimento("001", "1234", "56789-0");
		UUID antiga = UUID.randomUUID();
		UUID recente = UUID.randomUUID();
		UUID outroBeneficiario = UUID.randomUUID();
		var pedidoAntigo = new Solicitacao("BEN-001", "CONV-A", List.of("P-101"), "CREDOR-DEMO", conta);
		var pedidoRecente = new Solicitacao("BEN-001", "CONV-B", List.of("P-102"), "CREDOR-DEMO", conta);
		var outroPedido = new Solicitacao("BEN-002", "CONV-A", List.of("P-201"), "CREDOR-DEMO", conta);
		var prazo = Instant.now().plusSeconds(60);
		dados.registrar(antiga, "hash", json.writeValueAsString(pedidoAntigo), pedidoAntigo, prazo);
		dados.registrar(outroBeneficiario, "hash", json.writeValueAsString(outroPedido), outroPedido, prazo);
		dados.registrar(recente, "hash", json.writeValueAsString(pedidoRecente), pedidoRecente, prazo);
		dados.falhaEnvio(recente, 1, 422, null, "Parcela inelegível.", false);

		var primeira = dados.listar("BEN-001", "CONV-A", Long.MAX_VALUE, 1);
		assertThat(primeira.operacoes()).extracting(resumo -> resumo.id()).containsExactly(recente);
		assertThat(primeira.emAndamento()).isTrue();
		assertThat(primeira.versaoAgenda()).isEqualTo(1);

		var segunda = dados.listar("BEN-001", "CONV-A", Long.parseLong(primeira.proximoCursor()), 1);
		assertThat(segunda.operacoes()).extracting(resumo -> resumo.id()).containsExactly(antiga);
		assertThat(segunda.proximoCursor()).isNull();

		dados.falhaEnvio(antiga, 1, 422, null, "Parcela inelegível.", false);
		var atualizada = dados.listar("BEN-001", "CONV-A", Long.MAX_VALUE, 1);
		assertThat(atualizada.operacoes()).isEqualTo(primeira.operacoes());
		assertThat(atualizada.emAndamento()).isFalse();
		assertThat(atualizada.versaoAgenda()).isEqualTo(2);
	}

	private void tornarConsultaElegivel(UUID chave) {
		jdbc.sql("UPDATE solicitacoes_portabilidade SET proxima_consulta_em = 0 WHERE chave_idempotencia = :chave")
				.param("chave", chave.toString()).update();
	}

	@Test
	void liberaSomenteOConvenioAutorizadoEReaproveitaAIdentificacao() {
		assertThat(consultarAgenda("CONV-A").getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
		var solicitacao = new SolicitacaoOptIn("BEN-001", "CONV-A");
		var primeira = autorizar(solicitacao);
		var repetida = autorizar(solicitacao);

		assertThat(primeira.getStatusCode()).isEqualTo(HttpStatus.CREATED);
		assertThat(repetida.getStatusCode()).isEqualTo(HttpStatus.OK);
		assertThat(repetida.getBody()).isEqualTo(primeira.getBody());
		var liberada = consultarAgenda("CONV-A");
		assertThat(json.readValue(liberada.getBody(), new TypeReference<List<Parcela>>() {}))
				.extracting(Parcela::parcelaId)
				.containsExactly("P-101", "P-102", "P-104");
		assertThat(consultarAgenda("CONV-B").getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
	}

	private ResponseEntity<byte[]> autorizar(SolicitacaoOptIn solicitacao) {
		UUID id = UUID.randomUUID();
		byte[] corpo = json.writeValueAsBytes(solicitacao);
		var resposta = agenda.autorizar(id, hmac.assinar(CentralHttpContrato.OPT_IN, id, corpo), corpo);
		verificarAssinatura(resposta, CentralHttpContrato.OPT_IN, id);
		return resposta;
	}

	private ResponseEntity<byte[]> consultarAgenda(String convenio) {
		UUID id = UUID.randomUUID();
		byte[] identificacao = json.writeValueAsBytes(new SolicitacaoOptIn("BEN-001", convenio));
		var resposta = agenda.consultarAgenda("BEN-001", convenio, id,
				hmac.assinar(CentralHttpContrato.AGENDA, id, identificacao));
		verificarAssinatura(resposta, CentralHttpContrato.AGENDA, id);
		return resposta;
	}

	@Test
	void assinaErroDeNegocioDoEnvio() {
		UUID chave = UUID.randomUUID();
		byte[] corpo = json.writeValueAsBytes(new Solicitacao(
				"BEN-002", "CONV-A", List.of("P-201"), "CREDOR-DEMO",
				new ContaRecebimento("001", "1234", "56789-0")));
		var resposta = agenda.registrarPortabilidade(chave, hmac.assinar(CentralHttpContrato.ENVIO, chave, corpo), corpo).join();

		assertThat(resposta.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
		verificarAssinatura(resposta, CentralHttpContrato.ENVIO, chave);
	}

	private void verificarAssinatura(ResponseEntity<byte[]> resposta, String operacao, UUID id) {
		String contexto = CentralHttpContrato.contextoResposta(operacao, resposta.getStatusCode().value());
		assertThat(hmac.verificar(contexto, id, resposta.getBody(),
				resposta.getHeaders().getFirst(CentralHttpContrato.ASSINATURA))).isTrue();
	}

	@Test
	void registraEConsultaProtocoloPersistido() {
		ResponseEntity<?> resposta = (ResponseEntity<?>) central.registrar(Falha.REJEICAO).getResult();
		Resultado situacao = (Resultado) resposta.getBody();
		UUID protocolo = situacao.protocolo();

		assertThat(resposta.getStatusCode().value()).isEqualTo(202);
		assertThat(situacao.status()).isEqualTo(Situacao.PENDENTE);
		assertThat(jdbc.sql("SELECT status_final FROM portabilidades WHERE protocolo = :protocolo")
				.param("protocolo", protocolo.toString())
				.query(String.class)
				.single()).isEqualTo("REJEITADA");
		assertThat(central.consultar(protocolo).getBody()).isEqualTo(new Resultado(protocolo, Situacao.REJEITADA));
	}

}
