package com.teste_cielo.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.UUID;

import com.teste_cielo.backend.central.CentralConveniosMockController;
import com.teste_cielo.backend.agenda.AgendaContrato.Parcela;
import com.teste_cielo.backend.agenda.AgendaContrato.SolicitacaoOptIn;
import com.teste_cielo.backend.central.CentralAgendaMockController;
import com.teste_cielo.backend.central.CentralConveniosMockController.Falha;
import com.teste_cielo.backend.central.CentralConveniosMockController.Situacao;
import com.teste_cielo.backend.central.CentralConveniosMockController.Status;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.server.ResponseStatusException;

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

	@Test
	void contextLoads() {
	}

	@Test
	void liberaSomenteOConvenioAutorizadoEReaproveitaAIdentificacao() {
		verificarAgendaBloqueada("CONV-A");
		var solicitacao = new SolicitacaoOptIn("BEN-001", "CONV-A");
		var primeira = agenda.autorizar(solicitacao);
		var repetida = agenda.autorizar(solicitacao);

		assertThat(primeira.getStatusCode()).isEqualTo(HttpStatus.CREATED);
		assertThat(repetida.getStatusCode()).isEqualTo(HttpStatus.OK);
		assertThat(repetida.getBody()).isEqualTo(primeira.getBody());
		assertThat(agenda.consultarAgenda("BEN-001", "CONV-A"))
				.extracting(Parcela::parcelaId)
				.containsExactly("P-101", "P-102", "P-104");
		verificarAgendaBloqueada("CONV-B");
	}

	private void verificarAgendaBloqueada(String convenio) {
		assertThatThrownBy(() -> agenda.consultarAgenda("BEN-001", convenio))
				.isInstanceOfSatisfying(ResponseStatusException.class,
						erro -> assertThat(erro.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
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
