package com.casrusil.siierpai.modules.sso.security;

import com.casrusil.siierpai.modules.integration_sii.infrastructure.parser.CafParserTest;
import com.casrusil.siierpai.modules.sso.domain.model.UserInvitation;
import com.casrusil.siierpai.modules.sso.domain.port.out.UserInvitationRepository;
import com.casrusil.siierpai.modules.sso.infrastructure.web.AuthController;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.test.BaseIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Correcciones de la auditoría de seguridad y funciones incompletas, probadas de
 * punta a punta contra la base real.
 */
@AutoConfigureMockMvc
class AuditHardeningIntegrationTest extends BaseIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private UserInvitationRepository invitationRepository;

    private String json(Object body) throws Exception {
        return objectMapper.writeValueAsString(body);
    }

    private JsonNode register(String rut, String email) throws Exception {
        String body = mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(json(new AuthController.RegisterRequest(rut, "Empresa " + rut, email, "Clave-segura-123", true))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body);
    }

    private static String bearer(JsonNode registered) {
        return "Bearer " + registered.get("token").asText();
    }

    @Test
    void elRegistroRechazaRutConDigitoVerificadorMaloYClaveCorta() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(json(new AuthController.RegisterRequest("77000011-1", "X", "a@x.cl", "Clave-segura-123", true))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(json(new AuthController.RegisterRequest("77000007-6", "X", "b@x.cl", "corta", true))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void elEnvioDelF29NoFingeQueSeDeclaro() throws Exception {
        JsonNode empresa = register("77000008-4", "admin@f29.cl");

        mockMvc.perform(post("/api/v1/reports/f29/submit").param("period", "2026-11")
                        .header("Authorization", bearer(empresa)))
                .andExpect(status().isNotImplemented())
                .andExpect(jsonPath("$.status").value("NOT_SUBMITTED"));
    }

    @Test
    void soloAceptaCafDelRutDeLaEmpresaYRechazaXmlConDoctype() throws Exception {
        JsonNode empresa = register("77000009-2", "admin@caf.cl");

        // El CAF de prueba es del RUT 76086428-5, no de esta empresa.
        MockMultipartFile ajeno = new MockMultipartFile("file", "caf.xml", "text/xml",
                CafParserTest.cafXml("").getBytes(StandardCharsets.ISO_8859_1));
        String body = mockMvc.perform(multipart("/api/v1/sii/caf").file(ajeno).header("Authorization", bearer(empresa)))
                .andExpect(status().isBadRequest())
                .andReturn().getResponse().getContentAsString();
        assertThat(body).contains("otro RUT");

        MockMultipartFile xxe = new MockMultipartFile("file", "caf.xml", "text/xml",
                CafParserTest.cafXml("<?xml version=\"1.0\"?><!DOCTYPE A [<!ENTITY x SYSTEM \"file:///etc/passwd\">]>")
                        .getBytes(StandardCharsets.ISO_8859_1));
        String xxeBody = mockMvc.perform(multipart("/api/v1/sii/caf").file(xxe).header("Authorization", bearer(empresa)))
                .andExpect(status().isBadRequest())
                .andReturn().getResponse().getContentAsString();
        assertThat(xxeBody).doesNotContain("root:");
    }

    @Test
    void laSincronizacionBancariaSinProveedorNoCreaMovimientos() throws Exception {
        JsonNode empresa = register("77000010-6", "admin@banco.cl");
        mockMvc.perform(post("/api/v1/banking/connections").header("Authorization", bearer(empresa))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"bankName\":\"Banco\",\"accountNumber\":\"123\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/banking/sync").header("Authorization", bearer(empresa)))
                .andExpect(status().isConflict());
        mockMvc.perform(get("/api/v1/banking/transactions").header("Authorization", bearer(empresa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void laAuditoriaDeCierreDeUnMesVacioNoInventaObservaciones() throws Exception {
        JsonNode empresa = register("77000012-2", "admin@cierre.cl");

        mockMvc.perform(post("/api/v1/period-close/audit").header("Authorization", bearer(empresa))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"year\":2020,\"month\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.issuesFound.length()").value(0))
                .andExpect(jsonPath("$.readyToClose").value(true));
    }

    @Test
    void lasNotificacionesExigenSesionYNoAceptanOtroUsuario() throws Exception {
        int status = mockMvc.perform(get("/api/v1/notifications/subscribe").param("userId", "1"))
                .andReturn().getResponse().getStatus();
        assertThat(status).isIn(401, 403);
    }

    @Test
    void elInvitadoPuedeVerLaInvitacionYRegistrarseSinSesion() throws Exception {
        JsonNode empresa = register("77000013-0", "admin@invita.cl");
        CompanyId companyId = new CompanyId(UUID.fromString(empresa.get("companyId").asText()));
        UserInvitation inv = invitationRepository.save(UserInvitation.create("nuevo@invita.cl", companyId, "ACCOUNTANT"));

        mockMvc.perform(get("/api/v1/auth/invitations/" + inv.getToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("nuevo@invita.cl"))
                .andExpect(jsonPath("$.token").doesNotExist());

        mockMvc.perform(post("/api/v1/auth/invitations/accept").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + inv.getToken() + "\",\"fullName\":\"Nuevo\",\"password\":\"Clave-segura-456\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ACCOUNTANT"));

        // La invitación ya no sirve y el invitado entra con su clave.
        mockMvc.perform(get("/api/v1/auth/invitations/" + inv.getToken())).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"nuevo@invita.cl\",\"password\":\"Clave-segura-456\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void elRegistroExigeDeclararFacultadesYLaEmpresaQuedaPendiente() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rut\":\"77000031-9\",\"razonSocial\":\"X\",\"adminEmail\":\"c@x.cl\","
                                + "\"adminPassword\":\"Clave-segura-123\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(json(new AuthController.RegisterRequest("77000031-9", "X", "c@x.cl",
                                "Clave-segura-123", false))))
                .andExpect(status().isBadRequest());

        JsonNode empresa = register("77000032-7", "admin@pendiente.cl");
        mockMvc.perform(get("/api/v1/company/profile").header("Authorization", bearer(empresa)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verificationStatus").value("PENDING"))
                .andExpect(jsonPath("$.authorityDeclaredAt").exists());
    }

    @Test
    void unaEmpresaSinVerificarNoPuedeSubirCertificado() throws Exception {
        JsonNode empresa = register("77000033-5", "admin@sinverificar.cl");
        MockMultipartFile file = new MockMultipartFile("file", "cert.p12", "application/x-pkcs12",
                "no-importa".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/v1/company/certificate").file(file).param("password", "x")
                        .header("Authorization", bearer(empresa)))
                .andExpect(status().isConflict());
    }
}
