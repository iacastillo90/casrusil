package com.casrusil.siierpai.modules.sso;

import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.mail.EmailService;
import com.casrusil.siierpai.shared.test.BaseIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * P6 — criterio de aceptación: un contador con 3 empresas y un rol distinto en cada una
 * (ADMIN en la propia, ACCOUNTANT y AUDITOR en dos clientes que lo invitan). Con cada
 * empresa activa solo ve los datos de esa empresa y tiene solo los permisos de su rol en
 * ella. Todo por HTTP real (registro, invitación, aceptación, login, cambio de empresa).
 */
@AutoConfigureMockMvc
class MultiCompanyMembershipIntegrationTest extends BaseIntegrationTest {

    private static final String PASSWORD = "Contador123!";
    private static final AtomicInteger IP = new AtomicInteger(1);

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private InvoiceRepository invoiceRepository;

    @MockitoBean private EmailService emailService;

    @Test
    void contadorConTresEmpresasYRolesDistintos_soloVeLaEmpresaActiva() throws Exception {
        String stamp = UUID.randomUUID().toString().substring(0, 8);
        String contadorEmail = "contador-" + stamp + "@example.com";

        // 1. El contador se registra con su empresa A (queda ADMIN).
        Session contador = register(rut(1, stamp), "Estudio Contable " + stamp, contadorEmail);
        CompanyId companyA = contador.companyId;

        // 2. Dos clientes se registran por su cuenta y lo invitan con roles distintos.
        Session adminB = register(rut(2, stamp), "Cliente B " + stamp, "admin-b-" + stamp + "@example.com");
        Session adminC = register(rut(3, stamp), "Cliente C " + stamp, "admin-c-" + stamp + "@example.com");
        invite(adminB, contadorEmail, "ACCOUNTANT");
        invite(adminC, contadorEmail, "AUDITOR");

        // La vista previa avisa que el email ya tiene cuenta (se pedirá su contraseña actual).
        String tokenB = pendingToken(contadorEmail, adminB.companyId);
        JsonNode preview = json(perform(post("/api/v1/auth/invitations/validate")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("token", tokenB))), 200));
        assertTrue(preview.get("existingAccount").asBoolean());

        // Con una contraseña incorrecta no se acepta y la invitación sigue pendiente.
        perform(post("/api/v1/auth/invitations/accept").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("token", tokenB, "password", "otraClave999"))), 400);
        accept(tokenB);
        accept(pendingToken(contadorEmail, adminC.companyId));

        // 3. Un solo usuario, tres membresías con su rol.
        contador = login(contadorEmail);
        assertEquals(companyA, contador.companyId, "entra a su empresa por defecto");
        JsonNode me = me(contador);
        assertEquals("ADMIN", me.get("role").asText());
        Map<UUID, JsonNode> byCompany = new HashMap<>();
        me.get("companies").forEach(c -> byCompany.put(UUID.fromString(c.get("id").asText()), c));
        assertEquals(3, byCompany.size());
        assertEquals("ADMIN", byCompany.get(companyA.getValue()).get("role").asText());
        assertEquals("ACCOUNTANT", byCompany.get(adminB.companyId.getValue()).get("role").asText());
        assertEquals("AUDITOR", byCompany.get(adminC.companyId.getValue()).get("role").asText());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM sso.users WHERE email = ?", Integer.class,
                contadorEmail), "no se crean usuarios duplicados");

        // 4. Una factura distinta en cada empresa.
        UUID invoiceA = invoice(companyA, 1001L);
        UUID invoiceB = invoice(adminB.companyId, 2002L);
        UUID invoiceC = invoice(adminC.companyId, 3003L);

        // Empresa A (ADMIN): ve solo la factura de A y administra usuarios de A.
        assertEquals(Set.of(invoiceA.toString()), invoiceIds(contador));
        perform(auth(get("/api/v1/company/users"), contador), 200);

        // Empresa B (ACCOUNTANT): solo la factura de B; no administra usuarios.
        Session enB = switchTo(contador, byCompany.get(adminB.companyId.getValue()));
        assertEquals(adminB.companyId, enB.companyId);
        assertEquals("ACCOUNTANT", me(enB).get("role").asText());
        assertEquals(Set.of(invoiceB.toString()), invoiceIds(enB));
        perform(auth(get("/api/v1/company/users"), enB), 403);
        perform(auth(get("/api/v1/invoices/{id}", invoiceA), enB), 404);

        // Empresa C (AUDITOR): su rol no lista facturas; tampoco administra usuarios.
        Session enC = switchTo(enB, byCompany.get(adminC.companyId.getValue()));
        assertEquals(adminC.companyId, enC.companyId);
        assertEquals("AUDITOR", me(enC).get("role").asText());
        perform(auth(get("/api/v1/invoices"), enC), 403);
        perform(auth(get("/api/v1/company/users"), enC), 403);

        // Volver a A devuelve el rol ADMIN; la factura de C nunca se vio desde A ni B.
        Session deVueltaEnA = switchTo(enC, byCompany.get(companyA.getValue()));
        assertEquals("ADMIN", me(deVueltaEnA).get("role").asText());
        assertFalse(invoiceIds(deVueltaEnA).contains(invoiceC.toString()));

        // 5. Una membresía ajena no sirve para cambiar de empresa (404, sin revelar nada).
        UUID membershipOfAdminB = UUID.fromString(me(adminB).get("companies").get(0).get("membershipId").asText());
        perform(auth(post("/api/v1/auth/switch-company").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("membershipId", membershipOfAdminB))),
                deVueltaEnA), 404);

        // 6. El admin de B le quita el acceso: deja de poder entrar a B, pero conserva A y C.
        perform(auth(delete("/api/v1/sso/users/{id}", contador.userId), adminB), 204);
        perform(auth(post("/api/v1/auth/switch-company").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("membershipId",
                        byCompany.get(adminB.companyId.getValue()).get("membershipId").asText()))),
                deVueltaEnA), 404);
        perform(auth(get("/api/v1/auth/me"), enB), 401);
        // El token ya emitido para B deja de servir al instante en cualquier endpoint.
        perform(auth(get("/api/v1/invoices"), enB), 401);
        assertEquals(2, me(login(contadorEmail)).get("companies").size());
    }

    @Test
    void contadorCreaOtraEmpresaYQuedaComoAdmin() throws Exception {
        String stamp = UUID.randomUUID().toString().substring(0, 8);
        Session contador = register(rut(4, stamp), "Estudio " + stamp, "estudio-" + stamp + "@example.com");

        JsonNode created = json(perform(auth(post("/api/v1/auth/companies").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("rut", rut(5, stamp),
                        "razonSocial", "Cliente Nuevo " + stamp))), contador), 201));
        assertEquals("ADMIN", created.get("role").asText());
        assertEquals(contador.companyId, me(contador).has("companyId")
                ? new CompanyId(UUID.fromString(me(contador).get("companyId").asText())) : null,
                "crear una empresa no cambia la empresa activa");

        Session enNueva = switchTo(contador, created);
        assertEquals(UUID.fromString(created.get("id").asText()), enNueva.companyId.getValue());
        assertEquals(2, me(enNueva).get("companies").size());
    }

    @Test
    void invitacionAEmailNuevo_reinvitarAnulaLaAnterior_yNoSeInvitaAUnMiembro() throws Exception {
        String stamp = UUID.randomUUID().toString().substring(0, 8);
        Session admin = register(rut(6, stamp), "Pyme " + stamp, "pyme-" + stamp + "@example.com");
        String email = "vendedor-" + stamp + "@example.com";

        invite(admin, email, "USER");
        String first = pendingToken(email, admin.companyId);
        invite(admin, email, "SALES");
        String second = pendingToken(email, admin.companyId);
        assertFalse(first.equals(second));

        JsonNode pending = json(perform(auth(get("/api/v1/sso/users/invitations"), admin), 200));
        assertEquals(1, countEmail(pending, email), "queda una sola invitación vigente");
        assertTrue(pending.toString().indexOf(second) < 0, "el listado no expone el token");

        // La primera quedó anulada: 410.
        perform(post("/api/v1/auth/invitations/accept").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("token", first, "fullName", "Vendedor",
                        "password", PASSWORD))), 410);

        JsonNode accepted = json(perform(post("/api/v1/auth/invitations/accept").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("token", second, "fullName", "Vendedor",
                        "password", PASSWORD))), 200));
        assertEquals("SALES", accepted.get("role").asText());
        assertFalse(accepted.get("existingAccount").asBoolean());
        assertEquals("SALES", me(login(email)).get("role").asText());

        // Ya es miembro activo: invitarlo de nuevo es 409.
        perform(auth(post("/api/v1/sso/users/invite").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("email", email, "role", "USER"))), admin), 409);

        // Anular una invitación de otra empresa responde 404.
        Session otra = register(rut(7, stamp), "Otra " + stamp, "otra-" + stamp + "@example.com");
        invite(otra, "x-" + stamp + "@example.com", "USER");
        UUID ajena = UUID.fromString(json(perform(auth(get("/api/v1/sso/users/invitations"), otra), 200))
                .get(0).get("id").asText());
        perform(auth(delete("/api/v1/sso/users/invitations/{id}", ajena), admin), 404);
        perform(auth(delete("/api/v1/sso/users/invitations/{id}", ajena), otra), 204);
    }

    @Test
    void invitacionNoSeRepite_yElInvitadorSaleDeLaSesion() throws Exception {
        // D3 (A41 + A42).
        String stamp = UUID.randomUUID().toString().substring(0, 8);
        Session admin = register(rut(10, stamp), "Repite " + stamp, "repite-" + stamp + "@example.com");
        Session otraAdmin = register(rut(11, stamp), "Otra Repite " + stamp, "otra-rep-" + stamp + "@example.com");
        String email = "nuevo-" + stamp + "@example.com";

        org.mockito.Mockito.clearInvocations(emailService);
        invite(admin, email, "SALES");
        String first = pendingToken(email, admin.companyId);

        // A42: el invitador del correo es el usuario de la sesión (no un texto fijo ni otro usuario).
        Map<String, Object> adminRow = jdbc.queryForMap("select full_name, email from sso.users where id = ?",
                admin.userId);
        Object fullName = adminRow.get("full_name");
        String expectedInviter = fullName != null && !fullName.toString().isBlank()
                ? fullName.toString() : adminRow.get("email").toString();
        org.mockito.Mockito.verify(emailService).sendInvitationEmail(
                org.mockito.ArgumentMatchers.eq(email), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq(expectedInviter));

        // A41: la misma invitación (mismo email, mismo rol) no se repite ni manda otro correo.
        org.mockito.Mockito.clearInvocations(emailService);
        JsonNode repeated = json(perform(auth(post("/api/v1/sso/users/invite").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("email", email.toUpperCase(), "role", "SALES"))),
                admin), 409));
        assertEquals("INVITATION_ALREADY_PENDING", repeated.get("errorCode").asText(), repeated.toString());
        org.mockito.Mockito.verifyNoInteractions(emailService);
        assertEquals(first, pendingToken(email, admin.companyId), "la invitación vigente sigue siendo la misma");

        // Otra empresa sí puede invitar al mismo email.
        invite(otraAdmin, email, "SALES");

        // Ya miembro activo: 409 con código estable.
        perform(post("/api/v1/auth/invitations/accept").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("token", first, "fullName", "Nuevo",
                        "password", PASSWORD))), 200);
        JsonNode member = json(perform(auth(post("/api/v1/sso/users/invite").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("email", email, "role", "ACCOUNTANT"))), admin), 409));
        assertEquals("INVITATION_ALREADY_MEMBER", member.get("errorCode").asText(), member.toString());
    }

    @Test
    void elRolSeCambiaPorEmpresa_yLaEmpresaNoQuedaSinAdmin() throws Exception {
        String stamp = UUID.randomUUID().toString().substring(0, 8);
        Session adminA = register(rut(8, stamp), "Rol A " + stamp, "rol-a-" + stamp + "@example.com");
        Session adminB = register(rut(9, stamp), "Rol B " + stamp, "rol-b-" + stamp + "@example.com");
        String email = "socio-" + stamp + "@example.com";
        invite(adminA, email, "ACCOUNTANT");
        perform(post("/api/v1/auth/invitations/accept").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("token", pendingToken(email, adminA.companyId),
                        "fullName", "Socio", "password", PASSWORD))), 200);
        invite(adminB, email, "ACCOUNTANT");
        accept(pendingToken(email, adminB.companyId), email);
        Session socioEnA = login(email);
        UUID socioId = socioEnA.userId;
        perform(auth(get("/api/v1/invoices"), socioEnA), 200);

        // A lo sube a TREASURER: en B sigue siendo ACCOUNTANT.
        perform(auth(put("/api/v1/sso/users/{id}/role", socioId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"role\":\"TREASURER\"}"), adminA), 200);
        // El token que ya tenía toma el rol nuevo sin esperar a que venza (TREASURER no lista facturas).
        perform(auth(get("/api/v1/invoices"), socioEnA), 403);
        JsonNode me = me(login(email));
        Map<UUID, String> roles = new HashMap<>();
        me.get("companies").forEach(c -> roles.put(UUID.fromString(c.get("id").asText()), c.get("role").asText()));
        assertEquals("TREASURER", roles.get(adminA.companyId.getValue()));
        assertEquals("ACCOUNTANT", roles.get(adminB.companyId.getValue()));

        // El único ADMIN de A no puede bajarse a sí mismo de rol.
        perform(auth(put("/api/v1/sso/users/{id}/role", adminA.userId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"role\":\"USER\"}"), adminA), 409);

        // B no puede cambiar el rol de un usuario de A que no es miembro de B.
        perform(auth(put("/api/v1/sso/users/{id}/role", adminA.userId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"role\":\"USER\"}"), adminB), 404);
    }

    @Test
    void perfilDeLaEmpresa_soloLecturaDelEmisorParaContadorYVentas() throws Exception {
        String stamp = UUID.randomUUID().toString().substring(0, 8);
        String rut = rut(10, stamp);
        Session admin = register(rut, "Perfil " + stamp, "perfil-" + stamp + "@example.com");

        JsonNode full = json(perform(auth(get("/api/v1/company/profile"), admin), 200));
        assertTrue(full.has("createdAt"), "ADMIN recibe el perfil completo");

        for (String role : List.of("SALES", "ACCOUNTANT")) {
            String email = role.toLowerCase() + "-perfil-" + stamp + "@example.com";
            perform(auth(post("/api/v1/sso/users"), admin).contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(Map.of("email", email, "fullName", role,
                            "password", PASSWORD, "role", role))), 200);
            JsonNode issuer = json(perform(auth(get("/api/v1/company/profile"), login(email)), 200));
            assertEquals(rut, issuer.get("rut").asText());
            assertEquals("Perfil " + stamp, issuer.get("razonSocial").asText());
            assertFalse(issuer.has("createdAt"), role + " recibe solo los datos del emisor");
            // Solo lectura: no puede editar el perfil.
            perform(auth(put("/api/v1/company/profile"), login(email)).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"razonSocial\":\"Hackeada\"}"), 403);
        }

        String auditor = "auditor-perfil-" + stamp + "@example.com";
        perform(auth(post("/api/v1/sso/users"), admin).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("email", auditor, "fullName", "Auditor",
                        "password", PASSWORD, "role", "AUDITOR"))), 200);
        perform(auth(get("/api/v1/company/profile"), login(auditor)), 403);
    }

    // ------------------------------------------------------------------

    private record Session(String token, UUID userId, CompanyId companyId) {
    }

    private Session register(String rut, String razonSocial, String email) throws Exception {
        MvcResult result = mockMvc.perform(fromIp(post("/api/v1/auth/register"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("rut", rut, "razonSocial", razonSocial,
                        "adminEmail", email, "adminPassword", PASSWORD))))
                .andReturn();
        assertEquals(200, result.getResponse().getStatus(), result.getResponse().getContentAsString());
        return session(result);
    }

    private Session login(String email) throws Exception {
        MvcResult result = mockMvc.perform(fromIp(post("/api/v1/auth/login"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("email", email, "password", PASSWORD))))
                .andReturn();
        assertEquals(200, result.getResponse().getStatus(), result.getResponse().getContentAsString());
        return session(result);
    }

    private Session switchTo(Session from, JsonNode companySummary) throws Exception {
        MvcResult result = mockMvc.perform(auth(post("/api/v1/auth/switch-company"), from)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(
                        Map.of("membershipId", companySummary.get("membershipId").asText()))))
                .andReturn();
        assertEquals(200, result.getResponse().getStatus(), result.getResponse().getContentAsString());
        return session(result);
    }

    private Session session(MvcResult result) throws Exception {
        Cookie cookie = result.getResponse().getCookie("access_token");
        assertNotNull(cookie, "la sesión viaja en la cookie httpOnly");
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        assertFalse(body.has("token"), "el JWT no va en el body (R10)");
        return new Session(cookie.getValue(), UUID.fromString(body.get("userId").asText()),
                new CompanyId(UUID.fromString(body.get("companyId").asText())));
    }

    private void invite(Session admin, String email, String role) throws Exception {
        perform(auth(post("/api/v1/sso/users/invite"), admin).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("email", email, "role", role))), 200);
    }

    private void accept(String token) throws Exception {
        accept(token, null);
    }

    private void accept(String token, String expectedEmail) throws Exception {
        JsonNode accepted = json(perform(post("/api/v1/auth/invitations/accept").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("token", token, "password", PASSWORD))), 200));
        assertTrue(accepted.get("existingAccount").asBoolean());
        if (expectedEmail != null) {
            assertEquals(expectedEmail, accepted.get("email").asText());
        }
    }

    /** El token solo viaja en el correo (mockeado); en el test se lee de la base. */
    private String pendingToken(String email, CompanyId companyId) {
        return jdbc.queryForObject("SELECT token FROM sso.user_invitations WHERE email = ? AND target_company_id = ?"
                + " AND status = 'PENDING'", String.class, email, companyId.getValue());
    }

    private UUID invoice(CompanyId companyId, long folio) {
        Invoice invoice = invoiceRepository.save(Invoice.create(companyId, InvoiceType.FACTURA_ELECTRONICA, folio,
                "76000002-2", "11111111-1", LocalDate.now(), new BigDecimal("100"), new BigDecimal("19"),
                new BigDecimal("119"), List.of()));
        return invoice.getId();
    }

    private Set<String> invoiceIds(Session session) throws Exception {
        Set<String> ids = new HashSet<>();
        json(perform(auth(get("/api/v1/invoices"), session), 200)).forEach(i -> ids.add(i.get("id").asText()));
        return ids;
    }

    private JsonNode me(Session session) throws Exception {
        return json(perform(auth(get("/api/v1/auth/me"), session), 200));
    }

    private static int countEmail(JsonNode list, String email) {
        int count = 0;
        for (JsonNode node : list) {
            if (email.equals(node.get("email").asText())) {
                count++;
            }
        }
        return count;
    }

    private MvcResult perform(MockHttpServletRequestBuilder request, int expectedStatus) throws Exception {
        MvcResult result = mockMvc.perform(fromIp(request)).andReturn();
        assertEquals(expectedStatus, result.getResponse().getStatus(),
                request + " → " + result.getResponse().getContentAsString());
        return result;
    }

    private JsonNode json(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private static MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder request, Session session) {
        return request.header("Authorization", "Bearer " + session.token());
    }

    /** IP distinta por petición para no chocar con el límite de 10/min de login/registro. */
    private static MockHttpServletRequestBuilder fromIp(MockHttpServletRequestBuilder request) {
        int n = IP.getAndIncrement();
        return request.header("X-Forwarded-For", "10.77." + ((n >> 8) & 255) + "." + (n & 255));
    }

    /** RUT chileno válido (módulo 11) y único por corrida. */
    private static String rut(int index, String stamp) {
        int body = 60_000_000 + Math.abs((stamp + index).hashCode() % 9_000_000);
        int sum = 0;
        int factor = 2;
        for (char c : new StringBuilder(String.valueOf(body)).reverse().toString().toCharArray()) {
            sum += (c - '0') * factor;
            factor = factor == 7 ? 2 : factor + 1;
        }
        int rest = 11 - (sum % 11);
        String dv = rest == 11 ? "0" : rest == 10 ? "K" : String.valueOf(rest);
        return body + "-" + dv;
    }
}
