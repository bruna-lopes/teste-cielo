package com.teste_cielo.backend.service.porta;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import com.teste_cielo.backend.contrato.AgendaContrato.AutorizacaoRegistrada;
import com.teste_cielo.backend.contrato.AgendaContrato.Parcela;
import com.teste_cielo.backend.contrato.AgendaContrato.SolicitacaoOptIn;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.Recibo;
import com.teste_cielo.backend.contrato.PortabilidadeContrato.StatusCentral;

public interface CentralConvenios {
    AutorizacaoRegistrada autorizar(SolicitacaoOptIn solicitacao);

    List<Parcela> consultarAgenda(String beneficiarioId, String convenioId);

    Recibo enviar(UUID chave, byte[] corpo);

    Consulta consultarPortabilidade(UUID protocolo);

    record Consulta(StatusCentral resultado, Duration esperarAntesDeConsultar) {}
}
