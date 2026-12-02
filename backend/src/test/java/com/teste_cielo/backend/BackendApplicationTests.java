package com.teste_cielo.backend;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import com.teste_cielo.backend.central.CentralConveniosMockController;
import com.teste_cielo.backend.central.CentralConveniosMockController.Falha;
import com.teste_cielo.backend.central.CentralConveniosMockController.Situacao;
import com.teste_cielo.backend.central.CentralConveniosMockController.Status;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;

@SpringBootTest(properties = {
		"spring.datasource.url=jdbc:h2:mem:portabilidade;DB_CLOSE_DELAY=-1",
		"spring.datasource.username=sa",
		"spring.datasource.password=",
		"central.mock.atraso-confirmacao-ms=0"
})
class BackendApplicationTests {

	@Autowired
	private CentralConveniosMockController central;

	@Autowired
	private JdbcClient jdbc;

	@Test
	void contextLoads() {
	}

	@Test
	void registraEConsultaProtocoloPersistido() {
		ResponseEntity<?> resposta = (ResponseEntity<?>) central.registrar(Falha.REJEICAO).getResult();
		Situacao situacao = (Situacao) resposta.getBody();
		UUID protocolo = situacao.protocolo();

		assertThat(resposta.getStatusCode().value()).isEqualTo(202);
		assertThat(situacao.status()).isEqualTo(Status.PENDENTE);
		assertThat(jdbc.sql("SELECT status_final FROM portabilidades WHERE protocolo = :protocolo")
				.param("protocolo", protocolo)
				.query(String.class)
				.single()).isEqualTo("REJEITADA");
		assertThat(central.consultar(protocolo).getBody()).isEqualTo(new Situacao(protocolo, Status.REJEITADA));
	}

}
