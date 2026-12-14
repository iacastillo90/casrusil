package com.casrusil.siierpai.security;

import com.casrusil.siierpai.modules.ai_assistant.application.tools.SustainabilityReportTool;
import com.casrusil.siierpai.modules.fleet.domain.model.Vehicle;
import com.casrusil.siierpai.modules.fleet.domain.model.VehicleStatus;
import com.casrusil.siierpai.modules.fleet.domain.port.out.VehicleRepository;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository;
import com.casrusil.siierpai.modules.invoicing.infrastructure.persistence.entity.InvoiceEntity;
import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.sustainability.infrastructure.persistence.entity.SustainabilityRecordEntity;
import com.casrusil.siierpai.modules.sustainability.infrastructure.persistence.repository.SustainabilityRecordRepository;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Segunda ronda de fugas (AUDITORIA-FRONT-3, sección CRÍTICO), con dos empresas reales.
 * <ul>
 * <li>C4: la flota es por empresa; los vehículos de ejemplo de V2 no los ve nadie.</li>
 * <li>C5: el score verde y los reportes de huella suman solo la empresa del usuario.</li>
 * <li>C6: ninguna respuesta de usuarios contiene el hash de la contraseña.</li>
 * <li>P6 ronda 2: el WebSocket del dashboard y el control remoto OCPP, que cruzaban empresas,
 * quedan apagados por el flag de la P0 y responden 404.</li>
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

    @Autowired private VehicleRepository vehicleRepository;
    @Autowired private InvoiceRepository invoiceRepository;
    @Autowired private SustainabilityRecordRepository sustainabilityRecordRepository;
    @Autowired private SustainabilityReportTool sustainabilityReportTool;
    @Autowired private EntityManager entityManager;
    @Autowired private ObjectMapper objectMapper;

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

    // ------------------------------------------------------------------ C4

    @Test
    void c4_metricasDeFlota_soloVehiculosDeLaPropiaEmpresa() throws Exception {
        String stamp = UUID.randomUUID().toString().substring(0, 6);
        Vehicle a1 = vehicleRepository.save(vehicle(companyA, "A1" + stamp, VehicleStatus.AVAILABLE));
        vehicleRepository.save(vehicle(companyA, "A2" + stamp, VehicleStatus.IN_USE));
        Vehicle b1 = vehicleRepository.save(vehicle(companyB, "B1" + stamp, VehicleStatus.OUT_OF_SERVICE));

        var metricsA = objectMapper.readTree(body(get("/api/v1/fleet/metrics"), tokenA));
        assertEquals(2, metricsA.path("totalVehicles").asInt(), metricsA.toString());
        assertEquals(2, metricsA.path("activeVehicles").asInt(), metricsA.toString());
        assertEquals(1, metricsA.path("enRoute").asInt(), metricsA.toString());
        assertEquals(0, metricsA.path("maintenanceScheduled").asInt(), "A cuenta el vehículo de B en mantención");

        var metricsB = objectMapper.readTree(body(get("/api/v1/fleet/metrics"), tokenB));
        assertEquals(1, metricsB.path("totalVehicles").asInt(), metricsB.toString());
        assertEquals(1, metricsB.path("maintenanceScheduled").asInt(), metricsB.toString());

        // Búsquedas por id/patente de otra empresa no encuentran nada.
        assertTrue(vehicleRepository.findById(companyB, a1.getId()).isEmpty());
        assertTrue(vehicleRepository.findByLicensePlate(companyA, b1.getLicensePlate()).isEmpty());
        assertTrue(vehicleRepository.findById(companyA, a1.getId()).isPresent());
    }

    @Test
    void c4_empresaNueva_noVeLosVehiculosDeEjemploDeV2() throws Exception {
        // La base de test corre Flyway completo, así que los 3 vehículos de V2 existen.
        var metrics = objectMapper.readTree(body(get("/api/v1/fleet/metrics"), tokenA));
        assertEquals(0, metrics.path("totalVehicles").asInt(), "Una empresa nueva ve la flota de ejemplo: " + metrics);

        // Tampoco autorizan cargas OCPP: no tienen empresa.
        assertTrue(vehicleRepository.findOwnedByRfidTagForChargerAuthorization("RFID001").isEmpty());
    }

    private static Vehicle vehicle(CompanyId company, String plate, VehicleStatus status) {
        return Vehicle.builder().id(UUID.randomUUID()).companyId(company).licensePlate(plate).brand("Marca")
                .model("Modelo").year(2024).rfidTag("RF-" + plate).status(status).batteryLevel(50).build();
    }

    // ------------------------------------------------------------------ C5

    @Test
    void c5_scoreVerde_soloSumaLaHuellaDeLaPropiaEmpresa() throws Exception {
        // A emite 100 kg y B 9.000 kg. Antes se sumaban ambas (9.100 kg). D11: el puntaje
        // ya no sale de una heurística de demo, así que se compara la huella informada.
        footprint(companyA, 1001L, "Papelería", "100.00");
        footprint(companyB, 2001L, "Combustible", "9000.00");

        assertEquals(0, new BigDecimal("100").compareTo(greenFootprint(tokenA)),
                "A recibe la huella de B en su score verde");
        assertEquals(0, new BigDecimal("9000").compareTo(greenFootprint(tokenB)));
    }

    @Test
    void c5_reporteDeHuellaDeLaIa_soloVeLaPropiaEmpresa() {
        footprint(companyA, 1002L, "Papelería", "100.00");
        footprint(companyB, 2002L, "Combustible", "9000.00");
        YearMonth now = YearMonth.now();

        AtomicReference<String> report = new AtomicReference<>();
        CompanyContext.runInCompanyContext(companyA,
                () -> report.set(sustainabilityReportTool.getCarbonFootprintReport(now.getYear(), now.getMonthValue())));

        assertTrue(report.get().contains("Papelería"), report.get());
        assertFalse(report.get().contains("Combustible"), "El reporte de A muestra categorías de B: " + report.get());
        assertFalse(report.get().contains("9100") || report.get().contains("9.100"), report.get());
    }

    private void footprint(CompanyId company, long folio, String category, String kg) {
        Invoice invoice = invoiceRepository.save(Invoice.create(company, InvoiceType.FACTURA_ELECTRONICA, folio,
                "11111111-1", "22222222-2", LocalDate.now(), new BigDecimal("100"), new BigDecimal("19"),
                new BigDecimal("119"), List.of()));
        sustainabilityRecordRepository.saveAndFlush(new SustainabilityRecordEntity(UUID.randomUUID(),
                entityManager.getReference(InvoiceEntity.class, invoice.getId()), new BigDecimal(kg), category, 0.9));
    }

    private BigDecimal greenFootprint(String token) throws Exception {
        return objectMapper.readTree(body(get("/api/v1/financial-shield/health"), token))
                .path("greenScore").path("carbonFootprintKg").decimalValue();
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

    // ------------------------------------------------- WebSocket y OCPP remoto (flag)

    @Test
    void websocketDelDashboard_apagadoPorFlag_respondeComoRutaInexistente() throws Exception {
        // SockJS expone /info en cada endpoint STOMP; con el broker registrado responde 200.
        for (String path : List.of("/ws/dashboard/info", "/ws/alerts/info", "/ws/metrics/info")) {
            mockMvc.perform(get(path).header("Authorization", "Bearer " + tokenB)).andExpect(status().isNotFound());
        }
    }

    @Test
    void controlRemotoOcpp_apagadoPorFlag_respondeComoRutaInexistente() throws Exception {
        for (MockHttpServletRequestBuilder request : List.of(
                post("/api/v1/ocpp/remote/reset").param("ocppId", "CARGADOR-DE-A").param("type", "Hard"),
                post("/api/v1/ocpp/remote/start").param("ocppId", "CARGADOR-DE-A").param("connectorId", "1")
                        .param("idTag", "RF-B"),
                post("/api/v1/ocpp/remote/stop").param("ocppId", "CARGADOR-DE-A").param("transactionId", "1"),
                get("/api/v1/ocpp/remote/config/get").param("ocppId", "CARGADOR-DE-A"))) {
            mockMvc.perform(request.header("Authorization", "Bearer " + tokenB)).andExpect(status().isNotFound());
        }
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
