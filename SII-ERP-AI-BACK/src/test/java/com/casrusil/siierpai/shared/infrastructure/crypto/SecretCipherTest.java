package com.casrusil.siierpai.shared.infrastructure.crypto;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SecretCipherTest {

    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);

    @Test
    void cifraYDescifraBytesYTexto() {
        SecretCipher cipher = new SecretCipher(KEY, true);
        byte[] plain = "certificado-pfx".getBytes(StandardCharsets.UTF_8);

        byte[] stored = cipher.encrypt(plain);
        assertThat(stored).isNotEqualTo(plain);
        assertThat(cipher.decrypt(stored)).isEqualTo(plain);

        String storedText = cipher.encryptString("clave-del-certificado");
        assertThat(storedText).doesNotContain("clave-del-certificado");
        assertThat(cipher.decryptString(storedText)).isEqualTo("clave-del-certificado");
    }

    @Test
    void cadaCifradoUsaUnIvDistinto() {
        SecretCipher cipher = new SecretCipher(KEY, true);
        assertThat(cipher.encryptString("x")).isNotEqualTo(cipher.encryptString("x"));
    }

    @Test
    void leeDatosAntiguosEnTextoPlano() {
        SecretCipher cipher = new SecretCipher(KEY, true);
        assertThat(cipher.decryptString("clave-antigua")).isEqualTo("clave-antigua");
        assertThat(cipher.decrypt(new byte[] { 1, 2, 3 })).containsExactly(1, 2, 3);
    }

    @Test
    void conOtraLlaveNoDescifra() {
        byte[] stored = new SecretCipher(KEY, true).encrypt(new byte[] { 9, 9 });
        byte[] other = new byte[32];
        other[0] = 1;
        SecretCipher wrong = new SecretCipher(Base64.getEncoder().encodeToString(other), true);
        assertThatThrownBy(() -> wrong.decrypt(stored)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void rechazaLlavesDeLargoIncorrectoYExigeLlaveSiSeConfiguraAsi() {
        assertThatThrownBy(() -> new SecretCipher(Base64.getEncoder().encodeToString(new byte[16]), false))
                .isInstanceOf(IllegalStateException.class);
        SecretCipher withoutKey = new SecretCipher("", true);
        assertThatThrownBy(withoutKey::checkConfiguration).isInstanceOf(IllegalStateException.class);
        assertThat(new SecretCipher("", false).encryptString("x")).isEqualTo("x");
    }

    @Test
    void aceptaLaLlaveEnHexadecimalComoLaGeneraOpenssl() {
        // Mismo formato que `openssl rand -hex 32` (64 caracteres); la llave es de prueba.
        String hex = "00112233445566778899aabbccddeeff00112233445566778899aabbccddeeff";
        byte[] stored = new SecretCipher(hex, true).encrypt(new byte[] { 1, 2, 3 });
        assertThat(new SecretCipher(hex.toUpperCase(), true).decrypt(stored)).containsExactly(1, 2, 3);
        assertThatThrownBy(() -> new SecretCipher("zz-no-es-una-llave", false))
                .isInstanceOf(IllegalStateException.class);
    }
}
