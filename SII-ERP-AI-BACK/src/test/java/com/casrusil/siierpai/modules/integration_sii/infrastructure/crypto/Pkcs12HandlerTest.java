package com.casrusil.siierpai.modules.integration_sii.infrastructure.crypto;

import com.casrusil.siierpai.modules.integration_sii.domain.model.SiiCertificate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Usa certificados autofirmados generados con keytool solo para tests
 * (src/test/resources/crypto, clave "password"). No son certificados del SII.
 */
class Pkcs12HandlerTest {

    private static final String PASSWORD = "password";

    private Pkcs12Handler pkcs12Handler;

    @BeforeEach
    void setUp() {
        pkcs12Handler = new Pkcs12Handler();
    }

    private InputStream resource(String name) {
        InputStream is = getClass().getResourceAsStream("/crypto/" + name);
        assertNotNull(is, "falta el recurso de test " + name);
        return is;
    }

    @Test
    void loadCertificate_ShouldLoadValidCertificate() {
        SiiCertificate certificate = pkcs12Handler.loadCertificate(resource("test-cert.p12"), PASSWORD);

        assertNotNull(certificate.certificate());
        assertNotNull(certificate.privateKey());
        assertTrue(certificate.isValid());
        assertEquals(Pkcs12Handler.UNKNOWN_RUT, certificate.rut());
    }

    @Test
    void loadCertificate_ShouldExtractRutFromSerialNumber() {
        SiiCertificate certificate = pkcs12Handler.loadCertificate(resource("test-cert-rut.p12"), PASSWORD);

        assertEquals("12345678-5", certificate.rut());
    }

    @Test
    void loadCertificate_ShouldThrowException_WhenPasswordIsIncorrect() {
        InputStream is = resource("test-cert.p12");
        assertThrows(RuntimeException.class, () -> pkcs12Handler.loadCertificate(is, "wrongpassword"));
    }

    @Test
    void loadCertificate_ShouldThrowException_WhenFileDoesNotExist() {
        assertThrows(RuntimeException.class, () -> pkcs12Handler.loadCertificate("non-existent-file.p12", PASSWORD));
    }
}
