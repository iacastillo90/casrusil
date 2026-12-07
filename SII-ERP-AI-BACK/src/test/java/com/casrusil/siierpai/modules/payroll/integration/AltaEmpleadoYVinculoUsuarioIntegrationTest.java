package com.casrusil.siierpai.modules.payroll.integration;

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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * B15 — aceptación por HTTP real: el ADMIN da de alta a Pedro Rojas (dataset de la
 * auditoría v4) sin SQL, lo vincula a un usuario USER de su empresa y ese usuario ve su
 * ficha y sus liquidaciones en /employee. Aislamiento por empresa y validaciones.
 */
@AutoConfigureMockMvc
class AltaEmpleadoYVinculoUsuarioIntegrationTest extends BaseIntegrationTest {

    private static final String PASSWORD = "Remuneraciones123!";
    private static final AtomicInteger IP = new AtomicInteger(1);

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @MockitoBean private EmailService emailService;

    @Test
    void altaVinculoYPortalDelEmpleado() throws Exception {
        String stamp = UUID.randomUUID().toString().substring(0, 8);
        Session admin = register(companyRut(1, stamp), "Empresa A " + stamp, "admin-a-" + stamp + "@example.com");
        Session otherAdmin = register(companyRut(2, stamp), "Empresa B " + stamp, "admin-b-" + stamp + "@example.com");

        String pedroEmail = "pedro-" + stamp + "@example.com";
        createUser(admin, pedroEmail, "USER");
        Session pedro = login(pedroEmail);
        String salesEmail = "ventas-" + stamp + "@example.com";
        createUser(admin, salesEmail, "SALES");

        // Antes del vínculo: /employee dice que no está vinculado (404 con mensaje en español).
        JsonNode notLinked = json(perform(auth(get("/api/v1/payroll/employee/me"), pedro), 404));
        assertEquals("Tu usuario no está vinculado a una ficha de empleado", notLinked.get("message").asText());

        // Alta por API (antes solo por SQL).
        Map<String, Object> body = pedroRojas("12.345.678-5");
        JsonNode created = json(perform(auth(post("/api/v1/payroll/employees"), admin)
                .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)), 201));
        long id = created.get("id").asLong();
        assertEquals("12345678-5", created.get("rut").asText(), "RUT normalizado sin puntos");
        assertEquals("Capital", created.get("afp").asText());
        assertEquals("INDEFINIDO", created.get("contractType").asText());
        assertTrue(created.get("userId").isNull());

        // Aparece en el listado que ya usaba el front.
        JsonNode list = json(perform(auth(get("/api/v1/payroll/employees"), admin), 200));
        assertEquals(1, list.size());
        assertEquals("Pedro Rojas", list.get(0).get("name").asText());

        // Validaciones: RUT repetido 409, DV inválido 400, AFP desconocida 400, sueldo 0 400.
        perform(auth(post("/api/v1/payroll/employees"), admin).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(pedroRojas("12345678-5"))), 409);
        perform(auth(post("/api/v1/payroll/employees"), admin).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(pedroRojas("12345678-9"))), 400);
        Map<String, Object> badAfp = pedroRojas("11.111.111-1");
        badAfp.put("afp", "AFP Inventada");
        perform(auth(post("/api/v1/payroll/employees"), admin).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(badAfp)), 400);
        Map<String, Object> zero = pedroRojas("11.111.111-1");
        zero.put("baseSalary", 0);
        perform(auth(post("/api/v1/payroll/employees"), admin).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(zero)), 400);

        // Un usuario de otra empresa no se puede vincular (400); SALES no gestiona empleados (403).
        perform(auth(put("/api/v1/payroll/employees/{id}/user", id), admin).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("userId", otherAdmin.userId))), 400);
        perform(auth(post("/api/v1/payroll/employees"), login(salesEmail)).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(pedroRojas("11.111.111-1"))), 403);

        // Vínculo empleado ↔ usuario.
        JsonNode linked = json(perform(auth(put("/api/v1/payroll/employees/{id}/user", id), admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("userId", pedro.userId))), 200));
        assertEquals(pedro.userId.toString(), linked.get("userId").asText());

        // El mismo usuario no puede quedar en dos fichas de la empresa (409).
        JsonNode ana = json(perform(auth(post("/api/v1/payroll/employees"), admin)
                .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(anaSoto())), 201));
        perform(auth(put("/api/v1/payroll/employees/{id}/user", ana.get("id").asLong()), admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("userId", pedro.userId))), 409);

        // Portal del empleado: su ficha y sus liquidaciones (aún ninguna).
        JsonNode me = json(perform(auth(get("/api/v1/payroll/employee/me"), pedro), 200));
        assertEquals(id, me.get("id").asLong());
        assertEquals(0, json(perform(auth(get("/api/v1/payroll/employee/payslips"), pedro), 200)).size());

        // Edición.
        Map<String, Object> raise = pedroRojas("12345678-5");
        raise.put("baseSalary", 650000);
        JsonNode updated = json(perform(auth(put("/api/v1/payroll/employees/{id}", id), admin)
                .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(raise)), 200));
        assertEquals(0, updated.get("baseSalary").decimalValue().compareTo(new java.math.BigDecimal("650000")));
        assertEquals(pedro.userId.toString(), updated.get("userId").asText(), "editar no borra el vínculo");

        // Aislamiento: la otra empresa no ve ni toca la ficha.
        perform(auth(get("/api/v1/payroll/employees/{id}", id), otherAdmin), 404);
        perform(auth(put("/api/v1/payroll/employees/{id}", id), otherAdmin).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(raise)), 404);
        assertEquals(0, json(perform(auth(get("/api/v1/payroll/employees"), otherAdmin), 200)).size());

        // Desvincular.
        JsonNode unlinked = json(perform(auth(delete("/api/v1/payroll/employees/{id}/user", id), admin), 200));
        assertTrue(unlinked.get("userId").isNull());
        perform(auth(get("/api/v1/payroll/employee/me"), pedro), 404);
    }

    // ------------------------------------------------------------------

    private static Map<String, Object> pedroRojas(String rut) {
        Map<String, Object> body = new HashMap<>();
        body.put("rut", rut);
        body.put("fullName", "Pedro Rojas");
        body.put("baseSalary", 600000);
        body.put("afp", "AFP Capital");
        body.put("healthSystem", "Fonasa");
        body.put("contractType", "indefinido");
        body.put("hireDate", "2025-03-01");
        body.put("gender", "m");
        return body;
    }

    private static Map<String, Object> anaSoto() {
        Map<String, Object> body = new HashMap<>();
        body.put("rut", "11.111.111-1");
        body.put("fullName", "Ana Soto");
        body.put("baseSalary", 1200000);
        body.put("afp", "Capital");
        body.put("healthSystem", "Fonasa");
        return body;
    }

    private record Session(String token, UUID userId, CompanyId companyId) {
    }

    private void createUser(Session admin, String email, String role) throws Exception {
        perform(auth(post("/api/v1/sso/users"), admin).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("email", email, "fullName", role + " " + email,
                        "password", PASSWORD, "role", role))), 200);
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

    private Session session(MvcResult result) throws Exception {
        Cookie cookie = result.getResponse().getCookie("access_token");
        assertNotNull(cookie);
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        return new Session(cookie.getValue(), UUID.fromString(body.get("userId").asText()),
                new CompanyId(UUID.fromString(body.get("companyId").asText())));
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

    private static MockHttpServletRequestBuilder fromIp(MockHttpServletRequestBuilder request) {
        int n = IP.getAndIncrement();
        return request.header("X-Forwarded-For", "10.66." + ((n >> 8) & 255) + "." + (n & 255));
    }

    private static String companyRut(int index, String stamp) {
        int body = 60_000_000 + Math.abs((stamp + index).hashCode() % 9_000_000);
        int sum = 0;
        int factor = 2;
        for (char c : new StringBuilder(String.valueOf(body)).reverse().toString().toCharArray()) {
            sum += (c - '0') * factor;
            factor = factor == 7 ? 2 : factor + 1;
        }
        int rest = 11 - (sum % 11);
        return body + "-" + (rest == 11 ? "0" : rest == 10 ? "K" : String.valueOf(rest));
    }
}
