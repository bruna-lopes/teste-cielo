package com.teste_cielo.backend;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

import com.teste_cielo.backend.central.CentralConveniosMockController;
import com.teste_cielo.backend.agenda.AgendaContrato;
import com.teste_cielo.backend.agenda.AgendaContrato.Parcela;
import com.teste_cielo.backend.agenda.AgendaContrato.SolicitacaoOptIn;
import com.teste_cielo.backend.central.CentralAgendaMockController;
import com.teste_cielo.backend.central.CentralConveniosMockController.Falha;
import com.teste_cielo.backend.central.CentralConveniosMockController.Situacao;
import com.teste_cielo.backend.central.CentralConveniosMockController.Status;
import com.teste_cielo.backend.portabilidade.AssinaturaCentral;
import com.teste_cielo.backend.portabilidade.PortabilidadeContrato;
import org.junit.jupiter.api.Test;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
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
		}
		Flyway.configure().dataSource(url, "", "").load().migrate();
		try (var conexao = DriverManager.getConnection(url); var sql = conexao.createStatement();
				var envio = sql.executeQuery("""
						SELECT status, proximo_envio_em, tentativas_envio FROM solicitacoes_portabilidade
						WHERE chave_idempotencia = 'chave-anterior'
						""")) {
			assertThat(envio.next()).isTrue();
			assertThat(envio.getString("status")).isEqualTo("ENVIANDO");
			assertThat(envio.getObject("proximo_envio_em")).isEqualTo(0);
			assertThat(envio.getInt("tentativas_envio")).isZero();
		}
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
		var resposta = agenda.autorizar(id, hmac.assinar(AgendaContrato.OPT_IN, id, corpo), corpo);
		verificarAssinatura(resposta, AgendaContrato.OPT_IN, id);
		return resposta;
	}

	private ResponseEntity<byte[]> consultarAgenda(String convenio) {
		UUID id = UUID.randomUUID();
		byte[] identificacao = json.writeValueAsBytes(new SolicitacaoOptIn("BEN-001", convenio));
		var resposta = agenda.consultarAgenda("BEN-001", convenio, id,
				hmac.assinar(AgendaContrato.AGENDA, id, identificacao));
		verificarAssinatura(resposta, AgendaContrato.AGENDA, id);
		return resposta;
	}

	private void verificarAssinatura(ResponseEntity<byte[]> resposta, String operacao, UUID id) {
		String contexto = AgendaContrato.contextoResposta(operacao, resposta.getStatusCode().value());
		assertThat(hmac.verificar(contexto, id, resposta.getBody(),
				resposta.getHeaders().getFirst(PortabilidadeContrato.ASSINATURA))).isTrue();
	}

	@Test
	void registraEConsultaProtocoloPersistido() {
		ResponseEntity<?> resposta = (ResponseEntity<?>) central.registrar(Falha.REJEICAO).getResult();
		Situacao situacao = (Situacao) resposta.getBody();
		UUID protocolo = situacao.protocolo();

		assertThat(resposta.getStatusCode().value()).isEqualTo(202);
		assertThat(situacao.status()).isEqualTo(Status.PENDENTE);
		assertThat(jdbc.sql("SELECT status_final FROM portabilidades WHERE protocolo = :protocolo")
				.param("protocolo", protocolo.toString())
				.query(String.class)
				.single()).isEqualTo("REJEITADA");
		assertThat(central.consultar(protocolo).getBody()).isEqualTo(new Situacao(protocolo, Status.REJEITADA));
	}

}
