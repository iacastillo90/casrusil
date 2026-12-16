package com.casrusil.siierpai.modules.sso.security;

import com.casrusil.siierpai.modules.sso.domain.model.User;
import com.casrusil.siierpai.modules.sso.domain.model.UserRole;
import com.casrusil.siierpai.modules.sso.domain.port.out.UserRepository;
import com.casrusil.siierpai.modules.sso.infrastructure.security.JwtTokenProvider;
import com.casrusil.siierpai.modules.sso.infrastructure.web.AuthController;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.domain.valueobject.UserId;
import com.casrusil.siierpai.shared.test.BaseIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Aislamiento entre empresas y permisos de plataforma, probados de punta a punta
 * (filtro JWT, Spring Security, controladores y base de datos real).
 */
@AutoConfigureMockMvc
@TestPropertySource(properties = "app.platform.admin-company-ids=" + TenantIsolationIntegrationTest.PLATFORM_COMPANY)
class TenantIsolationIntegrationTest extends BaseIntegrationTest {

    static final String PLATFORM_COMPANY = "00000000-0000-0000-0000-0000000000aa";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private UserRepository userRepository;

    private JsonNode register(String rut, String email) throws Exception {
        var body = new AuthController.RegisterRequest(rut, "Empresa " + rut, email, "Clave-segura-123", true);
        String json = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(json);
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    @Test
    void adminDeUnaEmpresaNoPuedeUsarLaAdministracionGlobal() throws Exception {
        String token = register("77000001-7", "admin.global@empresa-a.cl").get("token").asText();

        for (String path : new String[] { "/api/v1/organizations", "/api/v1/users", "/api/v1/roles",
                "/api/v1/platform/companies", "/actuator/metrics" }) {
            mockMvc.perform(get(path).header("Authorization", bearer(token)))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void adminDeLaEmpresaOperadoraSiPuedeUsarLaAdministracionGlobal() throws Exception {
        CompanyId platform = new CompanyId(UUID.fromString(PLATFORM_COMPANY));
        User operador = userRepository.save(User.create("admin@operador.cl", "Admin operador",
                "hash-no-usado", UserRole.ADMIN, platform));
        String token = jwtTokenProvider.generateToken(operador.getId(), platform, UserRole.ADMIN);

        mockMvc.perform(get("/api/v1/organizations").header("Authorization", bearer(token)))
                .andExpect(status().isOk());
    }

    @Test
    void unTokenDeUnUsuarioQueNoExisteNoAutentica() throws Exception {
        String token = jwtTokenProvider.generateToken(UserId.generate(),
                new CompanyId(UUID.fromString(PLATFORM_COMPANY)), UserRole.ADMIN);

        int status = mockMvc.perform(get("/api/v1/organizations").header("Authorization", bearer(token)))
                .andReturn().getResponse().getStatus();
        assertThat(status).isIn(401, 403);
    }

    @Test
    void unUsuarioDesactivadoPierdeElAccesoAunqueSuTokenSigaVigente() throws Exception {
        CompanyId empresa = new CompanyId(UUID.randomUUID());
        User usuario = User.create("inactivo@empresa.cl", "Usuario inactivo", "hash-no-usado",
                UserRole.ADMIN, empresa);
        usuario.deactivate();
        userRepository.save(usuario);
        String token = jwtTokenProvider.generateToken(usuario.getId(), empresa, UserRole.ADMIN);

        int status = mockMvc.perform(get("/api/v1/sso/users").header("Authorization", bearer(token)))
                .andReturn().getResponse().getStatus();
        assertThat(status).isIn(401, 403);
    }

    @Test
    void elRolVigenteMandaSobreElRolGrabadoEnElToken() throws Exception {
        CompanyId empresa = new CompanyId(UUID.randomUUID());
        User usuario = userRepository.save(User.create("ventas@empresa.cl", "Vendedor", "hash-no-usado",
                UserRole.SALES, empresa));
        // Un token con rol ADMIN para alguien que hoy es SALES no da permisos de administrador.
        String token = jwtTokenProvider.generateToken(usuario.getId(), empresa, UserRole.ADMIN);

        mockMvc.perform(get("/api/v1/company/certificate").header("Authorization", bearer(token)))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminNoPuedeCambiarElRolDeUnUsuarioDeOtraEmpresa() throws Exception {
        JsonNode empresaA = register("77000002-5", "admin@empresa-a.cl");
        JsonNode empresaB = register("77000003-3", "admin@empresa-b.cl");

        String status = mockMvc.perform(put("/api/v1/sso/users/" + empresaB.get("userId").asText() + "/role")
                        .header("Authorization", bearer(empresaA.get("token").asText()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"USER\"}"))
                .andReturn().getResponse().getStatus() + "";
        assertThat(status).isIn("400", "403", "404");

        // El usuario de la empresa B sigue siendo ADMIN y sigue pudiendo entrar.
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"admin@empresa-b.cl\",\"password\":\"Clave-segura-123\"}"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .jsonPath("$.role").value("ADMIN"));
    }

    @Test
    void lasRespuestasConUsuariosNoIncluyenElHashDeLaClave() throws Exception {
        String token = register("77000004-1", "admin@empresa-c.cl").get("token").asText();

        String json = mockMvc.perform(post("/api/v1/sso/users")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"contador@empresa-c.cl\",\"fullName\":\"Contador\","
                                + "\"password\":\"Otra-clave-456\",\"role\":\"ACCOUNTANT\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(json).contains("contador@empresa-c.cl").doesNotContain("passwordHash").doesNotContain("$2a$");
    }

    @Test
    void sinTokenLasRutasProtegidasResponden401o403() throws Exception {
        int status = mockMvc.perform(get("/api/v1/invoices")).andReturn().getResponse().getStatus();
        assertThat(status).isIn(401, 403);
    }

    @Test
    void unaEmpresaNoPuedeLeerNiModificarRecursosDeOtraPorId() throws Exception {
        String tokenA = register("77000005-K", "admin@empresa-d.cl").get("token").asText();
        String tokenB = register("77000006-8", "admin@empresa-e.cl").get("token").asText();

        String projectJson = mockMvc.perform(post("/api/v1/projects")
                        .header("Authorization", bearer(tokenA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Obra A\",\"description\":\"Interna\",\"budget\":1000000}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String projectId = objectMapper.readTree(projectJson).get("id").asText();

        // La empresa B no lo ve ni lo cambia: 404, igual que un id inexistente.
        mockMvc.perform(get("/api/v1/projects/" + projectId).header("Authorization", bearer(tokenB)))
                .andExpect(status().isNotFound());
        mockMvc.perform(put("/api/v1/projects/" + projectId + "/status")
                        .header("Authorization", bearer(tokenB))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CANCELLED\"}"))
                .andExpect(status().isNotFound());

        // La empresa A sí, y el estado no cambió.
        mockMvc.perform(get("/api/v1/projects/" + projectId).header("Authorization", bearer(tokenA)))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .jsonPath("$.status").value(org.hamcrest.Matchers.not("CANCELLED")));

        String leadJson = mockMvc.perform(post("/api/v1/crm/leads")
                        .header("Authorization", bearer(tokenA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"contactName\":\"Ana\",\"companyName\":\"Cliente\","
                                + "\"email\":\"ana@cliente.cl\",\"phone\":\"+56900000000\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String leadId = objectMapper.readTree(leadJson).get("id").asText();

        mockMvc.perform(put("/api/v1/crm/leads/" + leadId + "/status")
                        .header("Authorization", bearer(tokenB))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"LOST\"}"))
                .andExpect(status().isNotFound());
    }
}
