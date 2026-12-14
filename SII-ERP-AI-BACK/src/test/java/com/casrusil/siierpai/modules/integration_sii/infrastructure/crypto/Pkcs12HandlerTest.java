package com.casrusil.siierpai.modules.integration_sii.infrastructure.crypto;

import com.casrusil.siierpai.modules.integration_sii.domain.model.SiiCertificate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.casrusil.siierpai.modules.integration_sii.domain.exception.CertificateValidationException;
import com.casrusil.siierpai.shared.domain.exception.ErrorCodes;

import java.io.ByteArrayInputStream;
import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Fixture: {@code src/test/resources/fixtures/dummy.p12} es un PKCS#12
 * autofirmado generado con keytool (password: "password"), sin datos reales.
 */
class Pkcs12HandlerTest {

    private static final String FIXTURE = "/fixtures/dummy.p12";
    private static final String PASSWORD = "password";

    private Pkcs12Handler pkcs12Handler;

    @BeforeEach
    void setUp() {
        pkcs12Handler = new Pkcs12Handler();
    }

    @Test
    void loadCertificate_ShouldLoadValidCertificate() throws Exception {
        try (InputStream is = getClass().getResourceAsStream(FIXTURE)) {
            assertNotNull(is, "No se encontró el fixture " + FIXTURE);

            SiiCertificate certificate = pkcs12Handler.loadCertificate(is, PASSWORD);

            assertNotNull(certificate);
            assertNotNull(certificate.certificate());
            assertNotNull(certificate.privateKey());
            assertEquals("UNKNOWN-RUT", certificate.rut());
        }
    }

    @Test
    void loadCertificate_ShouldThrowException_WhenPasswordIsIncorrect() throws Exception {
        try (InputStream is = getClass().getResourceAsStream(FIXTURE)) {
            assertNotNull(is, "No se encontró el fixture " + FIXTURE);
            assertThrows(RuntimeException.class, () -> pkcs12Handler.loadCertificate(is, "wrongpassword"));
        }
    }

    @Test
    void loadCertificate_ShouldThrowException_WhenFileDoesNotExist() {
        assertThrows(RuntimeException.class,
                () -> pkcs12Handler.loadCertificate("non-existent-file.p12", PASSWORD));
    }

    // ---- D8: RUT real del titular (A-8) y errores con código estable ----

    @Test
    void extraeElRutDelOtherNameChilenoDelSan() {
        var cert = TestCertificates.holder("JUAN PEREZ SOTO").rutInSan("12345678-5").certificate();

        assertEquals("12345678-5", pkcs12Handler.extractRutFromCert(cert));
        assertEquals("JUAN PEREZ SOTO", pkcs12Handler.extractHolderName(cert));
    }

    @Test
    void extraeElRutDelSerialNumberConPuntosYKMinuscula() {
        // 15.999.888-6 escrito con puntos
        var cert = TestCertificates.holder("ANA ROJAS").rutInSerialNumber("15.999.888-6").certificate();
        assertEquals("15999888-6", pkcs12Handler.extractRutFromCert(cert));
    }

    @Test
    void elRutDelSanTienePrioridadSobreOtrosCampos() {
        var cert = TestCertificates.holder("ANA ROJAS").rutInSan("12345678-5")
                .rutInSerialNumber("15999888-6").certificate();
        assertEquals("12345678-5", pkcs12Handler.extractRutFromCert(cert));
    }

    @Test
    void rutConDigitoVerificadorMaloNoSeAcepta() {
        var cert = TestCertificates.holder("SIN RUT VALIDO").rutInSerialNumber("12345678-9").certificate();
        assertEquals(Pkcs12Handler.UNKNOWN_RUT, pkcs12Handler.extractRutFromCert(cert));
    }

    @Test
    void cargaUnP12GeneradoConSuRut() {
        byte[] p12 = TestCertificates.holder("JUAN PEREZ").rutInSan("12345678-5").p12();

        SiiCertificate cert = pkcs12Handler.loadCertificate(new ByteArrayInputStream(p12), TestCertificates.PASSWORD);

        assertEquals("12345678-5", cert.rut());
        assertNotNull(cert.privateKey());
    }

    @Test
    void contrasenaIncorrectaDaCodigoEstable() {
        byte[] p12 = TestCertificates.holder("JUAN PEREZ").rutInSan("12345678-5").p12();

        CertificateValidationException ex = assertThrows(CertificateValidationException.class,
                () -> pkcs12Handler.loadCertificate(new ByteArrayInputStream(p12), "otra-clave"));

        assertEquals(ErrorCodes.CERTIFICATE_WRONG_PASSWORD, ex.getErrorCode());
        assertEquals("La contraseña del certificado es incorrecta.", ex.getMessage());
    }

    @Test
    void archivoQueNoEsP12DaCodigoEstable() {
        byte[] basura = "esto no es un certificado".getBytes();

        CertificateValidationException ex = assertThrows(CertificateValidationException.class,
                () -> pkcs12Handler.loadCertificate(new ByteArrayInputStream(basura), "x"));

        assertEquals(ErrorCodes.CERTIFICATE_INVALID_FILE, ex.getErrorCode());
    }
}
