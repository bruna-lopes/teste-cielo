package com.teste_cielo.backend.portabilidade;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class AssinaturaCentral {
    private final SecretKeySpec chave;

    public AssinaturaCentral(@Value("${central.hmac-secret:segredo-local-de-demonstracao}") String segredo) {
        chave = new SecretKeySpec(segredo.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }

    public String assinar(String contexto, UUID idempotencia, byte[] corpo) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(chave);
            mac.update((contexto + "\n" + idempotencia + "\n").getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(mac.doFinal(corpo));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC indisponível.", e);
        }
    }

    public boolean verificar(String contexto, UUID idempotencia, byte[] corpo, String assinatura) {
        if (assinatura == null || assinatura.length() != 64) return false;
        return MessageDigest.isEqual(assinar(contexto, idempotencia, corpo).getBytes(StandardCharsets.US_ASCII),
                assinatura.getBytes(StandardCharsets.US_ASCII));
    }

    public static String hash(byte[] corpo) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(corpo));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("SHA-256 indisponível.", e);
        }
    }
}
