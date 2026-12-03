package com.teste_cielo.backend.infra.central;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import com.teste_cielo.backend.contrato.CentralHttpContrato;

import org.junit.jupiter.api.Test;

class AssinaturaCentralTests {
    @Test
    void vinculaAssinaturaAoCorpoChaveEDirecaoDaMensagem() {
        var hmac = new AssinaturaCentral("segredo-teste");
        byte[] corpo = "{}".getBytes(StandardCharsets.UTF_8);
        UUID chave = UUID.randomUUID();
        String assinatura = hmac.assinar(CentralHttpContrato.ENVIO, chave, corpo);

        assertThat(hmac.verificar(CentralHttpContrato.ENVIO, chave, corpo, assinatura)).isTrue();
        assertThat(hmac.verificar(CentralHttpContrato.ENVIO, chave, new byte[] { 1 }, assinatura)).isFalse();
        assertThat(hmac.verificar(CentralHttpContrato.ENVIO, UUID.randomUUID(), corpo, assinatura)).isFalse();
        assertThat(hmac.verificar(CentralHttpContrato.ACEITE, chave, corpo, assinatura)).isFalse();
        assertThat(new AssinaturaCentral("outro-segredo")
                .verificar(CentralHttpContrato.ENVIO, chave, corpo, assinatura)).isFalse();
    }
}
