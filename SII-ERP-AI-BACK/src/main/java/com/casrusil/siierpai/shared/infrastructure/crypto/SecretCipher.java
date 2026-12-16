package com.casrusil.siierpai.shared.infrastructure.crypto;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

/**
 * Cifrado en reposo de secretos (certificados digitales y sus claves) con AES-256-GCM.
 *
 * <p>La llave llega por {@code app.crypto.secret-key} (variable {@code APP_CRYPTO_SECRET_KEY}):
 * 32 bytes aleatorios en hexadecimal (64 caracteres, {@code openssl rand -hex 32}) o en Base64
 * ({@code openssl rand -base64 32}). En el VPS se guarda en el {@code .env} del despliegue con
 * permisos 0600, nunca en el repositorio; más adelante puede inyectarla un KMS o Vault como la
 * misma variable de entorno. La llave nunca se guarda en la base.</p>
 *
 * <p>Los datos guardados antes de activar el cifrado (texto plano) se siguen leyendo, y quedan
 * cifrados la próxima vez que se guardan. Con {@code app.crypto.require-key=true} la aplicación
 * no arranca sin llave.</p>
 */
@Component
public class SecretCipher {

    private static final Logger log = LoggerFactory.getLogger(SecretCipher.class);

    static final String STRING_PREFIX = "enc:v1:";
    static final byte[] BYTES_MAGIC = "CSE1".getBytes(StandardCharsets.US_ASCII);
    private static final int IV_LENGTH = 12;
    private static final int TAG_BITS = 128;

    private final SecureRandom random = new SecureRandom();
    private final SecretKeySpec key;
    private final boolean requireKey;

    public SecretCipher(@Value("${app.crypto.secret-key:}") String base64Key,
                        @Value("${app.crypto.require-key:false}") boolean requireKey) {
        this.requireKey = requireKey;
        if (base64Key == null || base64Key.isBlank()) {
            this.key = null;
        } else {
            byte[] raw = parseKey(base64Key.trim());
            if (raw.length != 32) {
                throw new IllegalStateException("app.crypto.secret-key debe tener 32 bytes (AES-256)");
            }
            this.key = new SecretKeySpec(raw, "AES");
        }
    }

    /** Acepta 64 caracteres hexadecimales o Base64 de 32 bytes. */
    static byte[] parseKey(String value) {
        if (value.matches("(?i)[0-9a-f]{64}")) {
            byte[] raw = new byte[32];
            for (int i = 0; i < 32; i++) {
                raw[i] = (byte) Integer.parseInt(value.substring(i * 2, i * 2 + 2), 16);
            }
            return raw;
        }
        try {
            return Base64.getDecoder().decode(value);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(
                    "app.crypto.secret-key debe ser 64 caracteres hexadecimales o Base64 de 32 bytes");
        }
    }

    @PostConstruct
    void checkConfiguration() {
        if (key == null && requireKey) {
            throw new IllegalStateException(
                    "Falta APP_CRYPTO_SECRET_KEY: es obligatoria para guardar certificados digitales cifrados.");
        }
        if (key == null) {
            log.warn("APP_CRYPTO_SECRET_KEY no está configurada: los certificados se guardarán sin cifrar.");
        }
    }

    public boolean isEnabled() {
        return key != null;
    }

    public byte[] encrypt(byte[] plain) {
        if (plain == null || key == null) {
            return plain;
        }
        try {
            byte[] iv = new byte[IV_LENGTH];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] body = cipher.doFinal(plain);
            return ByteBuffer.allocate(BYTES_MAGIC.length + IV_LENGTH + body.length)
                    .put(BYTES_MAGIC).put(iv).put(body).array();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("No se pudo cifrar el secreto", e);
        }
    }

    public byte[] decrypt(byte[] stored) {
        if (stored == null || !isEncrypted(stored)) {
            return stored; // dato antiguo en texto plano
        }
        if (key == null) {
            throw new IllegalStateException("Hay datos cifrados y falta APP_CRYPTO_SECRET_KEY para leerlos.");
        }
        try {
            byte[] iv = Arrays.copyOfRange(stored, BYTES_MAGIC.length, BYTES_MAGIC.length + IV_LENGTH);
            byte[] body = Arrays.copyOfRange(stored, BYTES_MAGIC.length + IV_LENGTH, stored.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            return cipher.doFinal(body);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("No se pudo descifrar el secreto (¿cambió la llave?)", e);
        }
    }

    public String encryptString(String plain) {
        if (plain == null || key == null) {
            return plain;
        }
        return STRING_PREFIX + Base64.getEncoder().encodeToString(encrypt(plain.getBytes(StandardCharsets.UTF_8)));
    }

    public String decryptString(String stored) {
        if (stored == null || !stored.startsWith(STRING_PREFIX)) {
            return stored;
        }
        byte[] raw = Base64.getDecoder().decode(stored.substring(STRING_PREFIX.length()));
        return new String(decrypt(raw), StandardCharsets.UTF_8);
    }

    static boolean isEncrypted(byte[] data) {
        if (data.length < BYTES_MAGIC.length + IV_LENGTH) {
            return false;
        }
        for (int i = 0; i < BYTES_MAGIC.length; i++) {
            if (data[i] != BYTES_MAGIC[i]) {
                return false;
            }
        }
        return true;
    }
}
