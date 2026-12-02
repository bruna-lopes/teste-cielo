package com.teste_cielo.backend.portabilidade;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class AssinaturaCentralTests {
    @Test
    void vinculaAssinaturaAoCorpoChaveEDirecaoDaMensagem() {
        var hmac = new AssinaturaCentral("segredo-teste");
        byte[] corpo = "{}".getBytes(StandardCharsets.UTF_8);
        UUID chave = UUID.randomUUID();
        String assinatura = hmac.assinar(PortabilidadeContrato.ENVIO, chave, corpo);

        assertThat(hmac.verificar(PortabilidadeContrato.ENVIO, chave, corpo, assinatura)).isTrue();
        assertThat(hmac.verificar(PortabilidadeContrato.ENVIO, chave, new byte[] { 1 }, assinatura)).isFalse();
        assertThat(hmac.verificar(PortabilidadeContrato.ENVIO, UUID.randomUUID(), corpo, assinatura)).isFalse();
        assertThat(hmac.verificar(PortabilidadeContrato.ACEITE, chave, corpo, assinatura)).isFalse();
        assertThat(new AssinaturaCentral("outro-segredo")
                .verificar(PortabilidadeContrato.ENVIO, chave, corpo, assinatura)).isFalse();
    }
}
