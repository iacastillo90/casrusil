package com.casrusil.siierpai.modules.invoicing.integration;

import com.casrusil.siierpai.modules.integration_sii.domain.event.DtesDownloadedEvent;
import com.casrusil.siierpai.modules.integration_sii.domain.model.RcvBookType;
import com.casrusil.siierpai.modules.integration_sii.domain.model.RcvData;
import com.casrusil.siierpai.modules.invoicing.application.listener.DtesDownloadedListener;
import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.sso.domain.model.User;
import com.casrusil.siierpai.modules.sso.domain.model.UserRole;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import com.casrusil.siierpai.modules.sso.domain.port.out.UserRepository;
import com.casrusil.siierpai.modules.sso.infrastructure.security.JwtTokenProvider;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.test.BaseIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * D3 contra PostgreSQL real: el error de un folio del RCV (B06) queda guardado en la
 * empresa del evento y se ve en su listado y en sus alertas de auditoría, sin filtrarse
 * a otra empresa; /audit/reconciliation (F07) ya no inventa filas ni fija "2025-10".
 */
@AutoConfigureMockMvc
class ErroresSilenciososIntegrationTest extends BaseIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @Autowired private CompanyRepository companyRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private DtesDownloadedListener listener;

    private CompanyId companyA;
    private CompanyId companyB;
    private String adminA;
    private String adminB;
    private String salesA;

    @BeforeEach
    void setUp() {
        companyA = newCompany();
        companyB = newCompany();
        adminA = token(companyA, UserRole.ADMIN);
        adminB = token(companyB, UserRole.ADMIN);
        salesA = token(companyA, UserRole.SALES);
    }

    @Test
    void elFolioQueFallaQuedaVisibleSoloEnSuEmpresa_yseResuelve() throws Exception {
        RcvData ok = rcv(33, 501L);
        RcvData broken = rcv(999, 502L); // tipo de documento que no existe

        listener.handle(new DtesDownloadedEvent(companyA, RcvBookType.COMPRA, List.of(ok, broken)));
        JsonNode errors = waitForErrors(adminA, 1);

        JsonNode error = errors.get(0);
        assertEquals("RCV_SYNC", error.get("source").asText());
        assertEquals("Tipo 999 folio 502 de 76123456-7", error.get("reference").asText());
        assertEquals("RCV_DOCUMENT_INVALID", error.get("errorCode").asText());
        assertFalse(error.get("message").asText().isBlank());
        // El folio válido sí se registró.
        assertEquals(1, invoiceCount(companyA));

        // Visible en las alertas de auditoría (menú de notificaciones) de A.
        JsonNode alerts = json(call(get("/api/v1/audit/alerts"), adminA, 200));
        assertTrue(alerts.get("alerts").toString().contains("Tipo 999 folio 502"), alerts.toString());
        assertTrue(alerts.get("alerts").toString().contains("PROCESSING_ERROR"));

        // Nada se filtra a B; SALES no lo ve; B no puede resolverlo.
        assertEquals(0, json(call(get("/api/v1/invoices/processing-errors"), adminB, 200)).size());
        assertFalse(json(call(get("/api/v1/audit/alerts"), adminB, 200)).toString().contains("folio 502"));
        call(get("/api/v1/invoices/processing-errors"), salesA, 403);
        String id = error.get("id").asText();
        call(post("/api/v1/invoices/processing-errors/{id}/resolve", id), adminB, 404);

        call(post("/api/v1/invoices/processing-errors/{id}/resolve", id), adminA, 204);
        assertEquals(0, json(call(get("/api/v1/invoices/processing-errors"), adminA, 200)).size());
        call(post("/api/v1/invoices/processing-errors/{id}/resolve", id), adminA, 404);
    }

    @Test
    void volverASincronizarFoliosYaRegistradosNoEsError() throws Exception {
        listener.handle(new DtesDownloadedEvent(companyA, RcvBookType.COMPRA, List.of(rcv(33, 601L))));
        waitForInvoices(1);
        listener.handle(new DtesDownloadedEvent(companyA, RcvBookType.COMPRA, List.of(rcv(33, 601L), rcv(999, 602L))));

        JsonNode errors = waitForErrors(adminA, 1);
        assertEquals("Tipo 999 folio 602 de 76123456-7", errors.get(0).get("reference").asText());
        assertEquals(1, invoiceCount(companyA));
    }

    @Test
    void conciliacionSinPeriodoFijo_niFilasInventadas() throws Exception {
        // Sin sesión con el SII: 409 con código estable, en vez de las dos filas de ejemplo.
        JsonNode noToken = json(call(get("/api/v1/audit/reconciliation"), adminA, 409));
        assertEquals("SII_TOKEN_MISSING", noToken.get("errorCode").asText(), noToken.toString());
        JsonNode octubre = json(call(get("/api/v1/audit/reconciliation").param("period", "2025-10"), adminA, 409));
        assertEquals("SII_TOKEN_MISSING", octubre.get("errorCode").asText());

        JsonNode invalid = json(call(get("/api/v1/audit/reconciliation").param("period", "octubre"), adminA, 400));
        assertTrue(invalid.get("message").asText().contains("AAAA-MM"), invalid.toString());
    }

    private JsonNode waitForErrors(String token, int expected) throws Exception {
        JsonNode list = null;
        for (int i = 0; i < 100; i++) {
            list = json(call(get("/api/v1/invoices/processing-errors"), token, 200));
            if (list.size() >= expected) {
                return list;
            }
            Thread.sleep(100);
        }
        fail("No apareció el error esperado: " + list);
        return list;
    }

    private void waitForInvoices(int expected) throws Exception {
        for (int i = 0; i < 100; i++) {
            if (invoiceCount(companyA) >= expected) {
                return;
            }
            Thread.sleep(100);
        }
        fail("No se registró la factura");
    }

    private int invoiceCount(CompanyId company) {
        return jdbc.queryForObject("select count(*) from invoicing.invoices where company_id = ?", Integer.class,
                company.value());
    }

    private MvcResult call(MockHttpServletRequestBuilder request, String token, int status) throws Exception {
        MvcResult result = mockMvc.perform(request.header("Authorization", "Bearer " + token)).andReturn();
        assertEquals(status, result.getResponse().getStatus(), result.getResponse().getContentAsString());
        return result;
    }

    private JsonNode json(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private static RcvData rcv(int type, long folio) {
        return new RcvData(type, folio, "76123456-7", "Proveedor SpA", LocalDate.of(2026, 11, 5),
                new BigDecimal("119000"), new BigDecimal("100000"), new BigDecimal("19000"), "REGISTRO");
    }

    private String token(CompanyId company, UserRole role) {
        User user = userRepository.save(User.create(role + "-" + UUID.randomUUID() + "@example.com", "Usuario " + role,
                "$2a$10$AAAAAAAAAAAAAAAAAAAAAOhashDePruebaParaD3ErroresSilencioso", role, company));
        return jwtTokenProvider.generateToken(user.getId(), company, role);
    }

    private CompanyId newCompany() {
        Company company = new Company(CompanyId.generate(), randomRut(), "Empresa D3 SpA",
                "d3-" + UUID.randomUUID() + "@example.com", true, java.time.Instant.now(), "Av. Prueba 1", null,
                "+56 2 2222 3333", null, true, "Comercio", "475201", "Santiago");
        return companyRepository.save(company).getId();
    }

    private static String randomRut() {
        int body = ThreadLocalRandom.current().nextInt(60_000_000, 79_999_999);
        int sum = 0, factor = 2;
        for (int n = body; n > 0; n /= 10) {
            sum += (n % 10) * factor;
            factor = factor == 7 ? 2 : factor + 1;
        }
        int dv = 11 - (sum % 11);
        return body + "-" + (dv == 11 ? "0" : dv == 10 ? "K" : String.valueOf(dv));
    }
}
