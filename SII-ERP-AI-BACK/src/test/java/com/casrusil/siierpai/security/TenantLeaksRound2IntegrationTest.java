package com.casrusil.siierpai.security;

import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.sso.domain.model.User;
import com.casrusil.siierpai.modules.sso.domain.model.UserRole;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import com.casrusil.siierpai.modules.sso.domain.port.out.UserRepository;
import com.casrusil.siierpai.modules.sso.infrastructure.security.JwtTokenProvider;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.mail.EmailService;
import com.casrusil.siierpai.shared.test.BaseIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Segunda ronda de fugas (AUDITORIA-FRONT-3, sección CRÍTICO), con dos empresas reales.
 * <ul>
 * <li>C6: ninguna respuesta de usuarios contiene el hash de la contraseña.</li>
 * </ul>
 */
@AutoConfigureMockMvc
@Transactional
class TenantLeaksRound2IntegrationTest extends BaseIntegrationTest {

    /** Hash bcrypt con forma real, para detectar si se filtra textual. */
    private static final String HASH_A = "$2a$10$AAAAAAAAAAAAAAAAAAAAAOhashDeLaEmpresaAparaElTestC6xxxxx";
    private static final String HASH_B = "$2a$10$BBBBBBBBBBBBBBBBBBBBBOhashDeLaEmpresaBparaElTestC6xxxxx";

    @Autowired protected MockMvc mockMvc;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @Autowired private CompanyRepository companyRepository;
    @Autowired private UserRepository userRepository;

    @MockitoBean private EmailService emailService;

    protected CompanyId companyA;
    protected CompanyId companyB;
    private User adminA;
    private User accountantA;
    private User userB;
    private String tokenA;
    private String tokenB;

    @BeforeEach
    void seed() {
        String stamp = UUID.randomUUID().toString().substring(0, 8);
        companyA = companyRepository.save(Company.create("76100001-" + stamp.charAt(0), "Empresa A " + stamp,
                "a-" + stamp + "@example.com")).getId();
        companyB = companyRepository.save(Company.create("76100002-" + stamp.charAt(1), "Empresa B " + stamp,
                "b-" + stamp + "@example.com")).getId();
        adminA = userRepository.save(User.create("admin-a-" + stamp + "@example.com", "Admin A", HASH_A,
                UserRole.ADMIN, companyA));
        accountantA = userRepository.save(User.create("conta-a-" + stamp + "@example.com", "Conta A", HASH_A,
                UserRole.ACCOUNTANT, companyA));
        userB = userRepository.save(User.create("admin-b-" + stamp + "@example.com", "Admin B", HASH_B,
                UserRole.ADMIN, companyB));
        tokenA = jwtTokenProvider.generateToken(adminA.getId(), companyA, UserRole.ADMIN);
        tokenB = jwtTokenProvider.generateToken(userB.getId(), companyB, UserRole.ADMIN);
    }

    // ------------------------------------------------------------------ C6

    @Test
    void c6_usuariosDeLaEmpresa_sinPasswordHashYSoloDeLaPropia() throws Exception {
        String bodyA = body(get("/api/v1/company/users"), tokenA);
        assertNoSecrets(bodyA);
        assertTrue(bodyA.contains(adminA.getEmail()) && bodyA.contains(accountantA.getEmail()), bodyA);
        assertFalse(bodyA.contains(userB.getEmail()), "A ve usuarios de B: " + bodyA);
        assertTrue(bodyA.contains("\"fullName\"") && bodyA.contains("\"role\"") && bodyA.contains("\"active\""),
                "Faltan campos del DTO: " + bodyA);

        String bodyB = body(get("/api/v1/company/users"), tokenB);
        assertNoSecrets(bodyB);
        assertTrue(bodyB.contains(userB.getEmail()), bodyB);
        assertFalse(bodyB.contains(adminA.getEmail()), "B ve usuarios de A: " + bodyB);
    }

    @Test
    void c6_crearUsuarioYCambiarRol_noDevuelvenPasswordHash() throws Exception {
        String created = body(post("/api/v1/sso/users").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"nuevo-" + UUID.randomUUID() + "@example.com\",\"fullName\":\"Nuevo\","
                        + "\"password\":\"Clave-Segura-123!\",\"role\":\"ACCOUNTANT\"}"), tokenA);
        assertNoSecrets(created);
        assertFalse(created.contains("Clave-Segura-123!"), created);

        String updated = body(put("/api/v1/sso/users/{id}/role", accountantA.getId().getValue())
                .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"USER\"}"), tokenA);
        assertNoSecrets(updated);
    }

    // ----------------------------------------------------------------------------

    protected String body(MockHttpServletRequestBuilder builder, String token) throws Exception {
        return mockMvc.perform(builder.header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private static void assertNoSecrets(String json) {
        assertFalse(json.contains("passwordHash"), "La respuesta contiene passwordHash: " + json);
        assertFalse(json.contains("$2a$"), "La respuesta contiene un hash bcrypt: " + json);
        assertFalse(json.contains("preferences"), "La respuesta expone preferencias internas: " + json);
    }
}
