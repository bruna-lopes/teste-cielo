package com.teste_cielo.backend.service.porta;

import com.teste_cielo.backend.contrato.PortabilidadeContrato.Solicitacao;

public interface SerializadorSolicitacao {
    byte[] serializar(Solicitacao pedido);

    Solicitacao desserializar(String corpo);
}
