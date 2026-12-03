package com.teste_cielo.backend.infra.central;

import com.teste_cielo.backend.contrato.PortabilidadeContrato.Solicitacao;
import com.teste_cielo.backend.service.porta.SerializadorSolicitacao;

import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public class SolicitacaoJson implements SerializadorSolicitacao {
    private final ObjectMapper json;

    public SolicitacaoJson(ObjectMapper json) {
        this.json = json;
    }

    @Override
    public byte[] serializar(Solicitacao pedido) {
        return json.writeValueAsBytes(pedido);
    }

    @Override
    public Solicitacao desserializar(String corpo) {
        return json.readValue(corpo, Solicitacao.class);
    }
}
