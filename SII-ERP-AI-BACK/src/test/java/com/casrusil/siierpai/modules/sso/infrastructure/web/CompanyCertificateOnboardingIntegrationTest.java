package com.casrusil.siierpai.modules.sso.infrastructure.web;

import com.casrusil.siierpai.modules.integration_sii.domain.model.ChileanRut;
import com.casrusil.siierpai.modules.integration_sii.infrastructure.crypto.TestCertificates;
import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.sso.domain.model.User;
import com.casrusil.siierpai.modules.sso.domain.model.UserRole;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import com.casrusil.siierpai.modules.sso.domain.port.out.UserRepository;
import com.casrusil.siierpai.modules.sso.infrastructure.security.JwtTokenProvider;
import com.casrusil.siierpai.shared.domain.exception.ErrorCodes;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.test.BaseIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;

/**
 * D8 contra PostgreSQL real (Testcontainers, migración V24): el certificado de una
 * persona natural se acepta para una SpA, queda asociado solo a la empresa de la
 * sesión (CompanyContext) y los rechazos llegan con código estable y en español.
 */
@AutoConfigureMockMvc
class CompanyCertificateOnboardingIntegrationTest extends BaseIntegrationTest {

    private static final String RUT_FIRMANTE = "12345678-5";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @Autowired private CompanyRepository companyRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private JdbcTemplate jdbc;

    private CompanyId companyA;
    private String adminA;
    private String adminB;

    @BeforeEach
    void setUp() {
        companyA = newCompany();
        CompanyId companyB = newCompany();
        adminA = adminToken(companyA);
        adminB = adminToken(companyB);
    }

    @Test
    void spaSubeElCertificadoDeSuRepresentanteYOtraEmpresaNoLoVe() throws Exception {
        byte[] p12 = TestCertificates.holder("MARIA GONZALEZ LOPEZ").rutInSan(RUT_FIRMANTE).p12();

        MvcResult upload = upload(adminA, p12, TestCertificates.PASSWORD);

        assertEquals(200, upload.getResponse().getStatus(), upload.getResponse().getContentAsString());
        JsonNode info = json(upload);
        assertEquals(RUT_FIRMANTE, info.get("signerRut").asText());
        assertFalse(info.get("signerIsCompany").asBoolean());
        assertFalse(upload.getResponse().getContentAsString().contains(TestCertificates.PASSWORD));

        // Guardado con el RUT del firmante, para la empresa de la sesión y solo una fila.
        assertEquals(RUT_FIRMANTE, jdbc.queryForObject(
                "select signer_rut from sso.company_certificates where company_id = ?", String.class,
                companyA.value()));

        JsonNode statusA = json(mockMvc.perform(get("/api/v1/company/onboarding/certificate")
                .header("Authorization", "Bearer " + adminA)).andReturn());
        JsonNode statusB = json(mockMvc.perform(get("/api/v1/company/onboarding/certificate")
                .header("Authorization", "Bearer " + adminB)).andReturn());
        assertTrue(statusA.get("configured").asBoolean());
        assertEquals("MARIA GONZALEZ LOPEZ", statusA.get("signerName").asText());
        assertFalse(statusB.get("configured").asBoolean());

        // Reemplazar: sigue habiendo un certificado por empresa (índice único de V24).
        assertEquals(200, upload(adminA, TestCertificates.holder("OTRO FIRMANTE").rutInSan("15999888-6").p12(),
                TestCertificates.PASSWORD).getResponse().getStatus());
        assertEquals(1, jdbc.queryForObject(
                "select count(*) from sso.company_certificates where company_id = ?", Integer.class,
                companyA.value()));
    }

    @Test
    void contrasenaIncorrectaResponde400ConCodigoYMensajeEnEspanol() throws Exception {
        byte[] p12 = TestCertificates.holder("MARIA").rutInSan(RUT_FIRMANTE).p12();

        MvcResult result = upload(adminA, p12, "no-es-la-clave");

        assertEquals(400, result.getResponse().getStatus());
        JsonNode body = json(result);
        assertEquals(ErrorCodes.CERTIFICATE_WRONG_PASSWORD, body.get("errorCode").asText());
        assertEquals("La contraseña del certificado es incorrecta.", body.get("message").asText());
    }

    @Test
    void vencidoYSinRutRespondenConSuCodigo() throws Exception {
        MvcResult vencido = upload(adminA,
                TestCertificates.holder("MARIA").rutInSan(RUT_FIRMANTE).expired().p12(), TestCertificates.PASSWORD);
        MvcResult sinRut = upload(adminA, TestCertificates.holder("SIN RUT").p12(), TestCertificates.PASSWORD);

        assertEquals(ErrorCodes.CERTIFICATE_EXPIRED, json(vencido).get("errorCode").asText());
        assertEquals(ErrorCodes.CERTIFICATE_RUT_UNREADABLE, json(sinRut).get("errorCode").asText());
        assertEquals(0, jdbc.queryForObject(
                "select count(*) from sso.company_certificates where company_id = ?", Integer.class,
                companyA.value()));
    }

    private MvcResult upload(String token, byte[] p12, String password) throws Exception {
        return mockMvc.perform(multipart("/api/v1/company/onboarding/certificate")
                .file(new MockMultipartFile("file", "firmante.p12", "application/x-pkcs12", p12))
                .param("password", password)
                .header("Authorization", "Bearer " + token)).andReturn();
    }

    private JsonNode json(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private CompanyId newCompany() {
        int body = ThreadLocalRandom.current().nextInt(60_000_000, 79_999_999);
        String rut = body + "-" + ChileanRut.computeDv(String.valueOf(body));
        Company company = new Company(CompanyId.generate(), rut, "Sociedad de Prueba SpA",
                "d8-" + UUID.randomUUID() + "@example.com", true, Instant.now(), "Av. Prueba 100", null,
                "+56 2 2222 2222", null, true, "Servicios", "620100", "Santiago");
        return companyRepository.save(company).getId();
    }

    private String adminToken(CompanyId companyId) {
        String hash = "$2a$10$AAAAAAAAAAAAAAAAAAAAAOhashDePruebaParaD8Certificadoxxxxxx";
        User admin = userRepository.save(User.create("admin-" + UUID.randomUUID() + "@example.com", "Admin",
                hash, UserRole.ADMIN, companyId));
        return jwtTokenProvider.generateToken(admin.getId(), companyId, UserRole.ADMIN);
    }
}
