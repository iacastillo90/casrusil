package com.casrusil.siierpai.modules.sso.application.service;

import com.casrusil.siierpai.modules.integration_sii.domain.exception.CertificateValidationException;
import com.casrusil.siierpai.modules.integration_sii.domain.model.SiiCertificate;
import com.casrusil.siierpai.modules.integration_sii.infrastructure.crypto.Pkcs12Handler;
import com.casrusil.siierpai.modules.integration_sii.infrastructure.crypto.TestCertificates;
import com.casrusil.siierpai.modules.sso.domain.exception.CertificateNotFoundException;
import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.sso.domain.model.CompanyCertificate;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyCertificateRepository;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import com.casrusil.siierpai.shared.domain.exception.ErrorCodes;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.crypto.SecretCipher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * D8: el certificado es de una persona natural (representante legal o firmante
 * autorizado). Usa .p12 reales generados en el test y el {@link Pkcs12Handler} real.
 */
class CompanyCertificateServiceTest {

    /** SpA: persona jurídica con RUT ≥ 50.000.000. */
    private static final String RUT_SPA = "76123456-0";
    /** Representante legal / firmante autorizado de la SpA. */
    private static final String RUT_REPRESENTANTE = "12345678-5";
    /** Empresa individual: el RUT de la empresa es el de la persona. */
    private static final String RUT_EMPRESA_INDIVIDUAL = "15999888-6";
    /** Otra persona jurídica. */
    private static final String RUT_OTRA_SOCIEDAD = "96543210-8";

    private CompanyRepository companyRepository;
    private InMemoryCertificates certificateRepository;
    private SecretCipher cipher;
    private CompanyCertificateService service;

    @BeforeEach
    void setUp() {
        companyRepository = mock(CompanyRepository.class);
        certificateRepository = new InMemoryCertificates();
        cipher = new SecretCipher("test-key");
        service = new CompanyCertificateService(companyRepository, certificateRepository, new Pkcs12Handler(),
                cipher);
    }

    @Test
    void aceptaElCertificadoDeUnaPersonaDistintaALaSpaYGuardaSuRutComoFirmante() {
        CompanyId spa = company(RUT_SPA);
        byte[] p12 = TestCertificates.holder("MARIA GONZALEZ LOPEZ").rutInSan(RUT_REPRESENTANTE).p12();

        var info = service.upload(spa, p12, TestCertificates.PASSWORD);

        assertEquals(RUT_REPRESENTANTE, info.signerRut());
        assertEquals(RUT_REPRESENTANTE, info.rut());
        assertEquals("MARIA GONZALEZ LOPEZ", info.signerName());
        assertFalse(info.signerIsCompany());
        CompanyCertificate stored = certificateRepository.findByCompanyId(spa.value()).orElseThrow();
        assertEquals(RUT_REPRESENTANTE, stored.getSignerRut());
        // El RUT guardado es el que se usa al firmar (RutEnvia).
        assertEquals(RUT_REPRESENTANTE, service.require(spa).rut());
    }

    @Test
    void aceptaElCertificadoDeUnaEmpresaIndividualConElMismoRut() {
        CompanyId individual = company(RUT_EMPRESA_INDIVIDUAL);
        byte[] p12 = TestCertificates.holder("PEDRO SOTO").rutInSerialNumber("15.999.888-6").p12();

        var info = service.upload(individual, p12, TestCertificates.PASSWORD);

        assertEquals(RUT_EMPRESA_INDIVIDUAL, info.signerRut());
        assertTrue(info.signerIsCompany());
    }

    @Test
    void rechazaCertificadoVencido() {
        CompanyId spa = company(RUT_SPA);
        byte[] p12 = TestCertificates.holder("MARIA GONZALEZ").rutInSan(RUT_REPRESENTANTE).expired().p12();

        var ex = assertThrows(CertificateValidationException.class,
                () -> service.upload(spa, p12, TestCertificates.PASSWORD));

        assertEquals(ErrorCodes.CERTIFICATE_EXPIRED, ex.getErrorCode());
        assertTrue(ex.getMessage().startsWith("El certificado está vencido"), ex.getMessage());
        assertTrue(certificateRepository.isEmpty());
    }

    @Test
    void rechazaCertificadoQueAunNoRige() {
        CompanyId spa = company(RUT_SPA);
        byte[] p12 = TestCertificates.holder("MARIA GONZALEZ").rutInSan(RUT_REPRESENTANTE)
                .validity(Instant.now().plus(Duration.ofDays(2)), Instant.now().plus(Duration.ofDays(400))).p12();

        var ex = assertThrows(CertificateValidationException.class,
                () -> service.upload(spa, p12, TestCertificates.PASSWORD));

        assertEquals(ErrorCodes.CERTIFICATE_NOT_YET_VALID, ex.getErrorCode());
    }

    @Test
    void rechazaContrasenaIncorrecta() {
        CompanyId spa = company(RUT_SPA);
        byte[] p12 = TestCertificates.holder("MARIA GONZALEZ").rutInSan(RUT_REPRESENTANTE).p12();

        var ex = assertThrows(CertificateValidationException.class,
                () -> service.upload(spa, p12, "no-es-la-clave"));

        assertEquals(ErrorCodes.CERTIFICATE_WRONG_PASSWORD, ex.getErrorCode());
        assertTrue(certificateRepository.isEmpty());
    }

    @Test
    void rechazaContrasenaVacia() {
        CompanyId spa = company(RUT_SPA);
        var ex = assertThrows(CertificateValidationException.class,
                () -> service.upload(spa, new byte[] { 1 }, ""));
        assertEquals(ErrorCodes.CERTIFICATE_PASSWORD_REQUIRED, ex.getErrorCode());
    }

    @Test
    void rechazaArchivoInvalidoOVacio() {
        CompanyId spa = company(RUT_SPA);

        var vacio = assertThrows(CertificateValidationException.class,
                () -> service.upload(spa, new byte[0], "x"));
        var basura = assertThrows(CertificateValidationException.class,
                () -> service.upload(spa, "no soy un p12".getBytes(), "x"));

        assertEquals(ErrorCodes.CERTIFICATE_INVALID_FILE, vacio.getErrorCode());
        assertEquals(ErrorCodes.CERTIFICATE_INVALID_FILE, basura.getErrorCode());
    }

    @Test
    void rechazaCertificadoSinRutLegible() {
        CompanyId spa = company(RUT_SPA);
        byte[] p12 = TestCertificates.holder("SIN RUT").p12();

        var ex = assertThrows(CertificateValidationException.class,
                () -> service.upload(spa, p12, TestCertificates.PASSWORD));

        assertEquals(ErrorCodes.CERTIFICATE_RUT_UNREADABLE, ex.getErrorCode());
        assertTrue(certificateRepository.isEmpty());
    }

    @Test
    void rechazaCertificadoConRutDeOtraPersonaJuridica() {
        CompanyId spa = company(RUT_SPA);
        byte[] p12 = TestCertificates.holder("OTRA SOCIEDAD SPA").rutInSan(RUT_OTRA_SOCIEDAD).p12();

        var ex = assertThrows(CertificateValidationException.class,
                () -> service.upload(spa, p12, TestCertificates.PASSWORD));

        assertEquals(ErrorCodes.CERTIFICATE_HOLDER_NOT_NATURAL_PERSON, ex.getErrorCode());
        assertTrue(ex.getMessage().contains("persona natural"), ex.getMessage());
    }

    @Test
    void guardaArchivoYContrasenaCifrados() {
        CompanyId spa = company(RUT_SPA);
        byte[] p12 = TestCertificates.holder("MARIA").rutInSan(RUT_REPRESENTANTE).p12();

        service.upload(spa, p12, TestCertificates.PASSWORD);

        CompanyCertificate stored = certificateRepository.findByCompanyId(spa.value()).orElseThrow();
        assertNotEquals(TestCertificates.PASSWORD, stored.getPassword());
        assertEquals(TestCertificates.PASSWORD, cipher.decrypt(stored.getPassword()));
        assertArrayEquals(p12, cipher.decryptBytes(stored.getCertificateData()));
    }

    @Test
    void cadaEmpresaTieneSuPropioCertificadoYNoVeElDeOtra() {
        CompanyId empresaA = company(RUT_SPA);
        CompanyId empresaB = company(RUT_EMPRESA_INDIVIDUAL);
        CompanyId empresaSinCertificado = company("77111222-" + dvFor(77111222));

        service.upload(empresaA, TestCertificates.holder("FIRMANTE A").rutInSan(RUT_REPRESENTANTE).p12(),
                TestCertificates.PASSWORD);
        service.upload(empresaB, TestCertificates.holder("FIRMANTE B").rutInSan(RUT_EMPRESA_INDIVIDUAL).p12(),
                TestCertificates.PASSWORD);

        SiiCertificate certA = service.require(empresaA);
        SiiCertificate certB = service.require(empresaB);
        assertEquals(RUT_REPRESENTANTE, certA.rut());
        assertEquals(RUT_EMPRESA_INDIVIDUAL, certB.rut());
        assertNotEquals(certA.certificate().getSerialNumber(), certB.certificate().getSerialNumber());
        assertTrue(service.load(empresaSinCertificado).isEmpty());
        assertTrue(service.info(empresaSinCertificado).isEmpty());
        var ex = assertThrows(CertificateNotFoundException.class, () -> service.require(empresaSinCertificado));
        assertEquals(ErrorCodes.CERTIFICATE_NOT_FOUND, ex.getErrorCode());
    }

    @Test
    void subirOtroCertificadoReemplazaElAnteriorDeLaMismaEmpresa() {
        CompanyId spa = company(RUT_SPA);
        service.upload(spa, TestCertificates.holder("PRIMERO").rutInSan(RUT_REPRESENTANTE).p12(),
                TestCertificates.PASSWORD);
        service.upload(spa, TestCertificates.holder("SEGUNDO").rutInSan("15999888-6").p12(),
                TestCertificates.PASSWORD);

        assertEquals(1, certificateRepository.size());
        assertEquals("15999888-6", service.info(spa).orElseThrow().signerRut());
        assertEquals("SEGUNDO", service.info(spa).orElseThrow().signerName());
    }

    @Test
    void certificadoGuardadoIlegibleDaCodigoEstable() {
        CompanyId spa = company(RUT_SPA);
        certificateRepository.save(new CompanyCertificate(UUID.randomUUID(), spa.value(), new byte[0], "changeme",
                null));

        var ex = assertThrows(CertificateValidationException.class, () -> service.load(spa));

        assertEquals(ErrorCodes.CERTIFICATE_STORED_UNREADABLE, ex.getErrorCode());
    }

    private CompanyId company(String rut) {
        CompanyId id = CompanyId.random();
        Company company = mock(Company.class);
        when(company.getRut()).thenReturn(rut);
        when(companyRepository.findById(id)).thenReturn(Optional.of(company));
        return id;
    }

    private static String dvFor(int number) {
        return com.casrusil.siierpai.modules.integration_sii.domain.model.ChileanRut.computeDv(
                String.valueOf(number));
    }

    /** Repositorio en memoria (sin el índice único de V24: el test comprueba que el servicio reusa el id). */
    private static final class InMemoryCertificates implements CompanyCertificateRepository {
        private final Map<UUID, CompanyCertificate> byId = new HashMap<>();

        @Override
        public Optional<CompanyCertificate> findByCompanyId(UUID companyId) {
            return byId.values().stream().filter(c -> c.getCompanyId().equals(companyId)).findFirst();
        }

        @Override
        public CompanyCertificate save(CompanyCertificate certificate) {
            byId.put(certificate.getId(), certificate);
            return certificate;
        }

        boolean isEmpty() {
            return byId.isEmpty();
        }

        int size() {
            return byId.size();
        }
    }
}
