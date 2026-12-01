package com.casrusil.siierpai.security;

import com.casrusil.siierpai.modules.energy.application.service.monitoring.DashboardService;
import com.casrusil.siierpai.modules.energy.application.service.reporting.RevenueReportService;
import com.casrusil.siierpai.modules.energy.domain.model.ChargingSession;
import com.casrusil.siierpai.modules.energy.domain.model.ConnectorId;
import com.casrusil.siierpai.modules.energy.domain.model.EnergyMeasurement;
import com.casrusil.siierpai.modules.energy.domain.model.OcppIdentifier;
import com.casrusil.siierpai.modules.energy.domain.model.SessionId;
import com.casrusil.siierpai.modules.energy.domain.model.StationId;
import com.casrusil.siierpai.modules.energy.domain.model.monitoring.AlertId;
import com.casrusil.siierpai.modules.energy.domain.port.out.AlertRepository;
import com.casrusil.siierpai.modules.energy.domain.port.out.ChargingSessionRepository;
import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.sso.domain.model.User;
import com.casrusil.siierpai.modules.sso.domain.model.UserRole;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import com.casrusil.siierpai.modules.sso.domain.port.out.UserRepository;
import com.casrusil.siierpai.modules.sso.infrastructure.security.JwtTokenProvider;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import com.casrusil.siierpai.shared.infrastructure.mail.EmailService;
import com.casrusil.siierpai.shared.test.BaseIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * C7 / P6 (AUDITORIA-FRONT-3): charging_sessions, energy_measurements y energy_alerts
 * tienen company_id (V6) y toda lectura filtra por él. Dos empresas reales, cada una con
 * su estación, sesiones, mediciones y alertas; ninguna ve las de la otra.
 */
@AutoConfigureMockMvc
@Transactional
class TenantEnergyIsolationIntegrationTest extends BaseIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @Autowired private CompanyRepository companyRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private ChargingSessionRepository sessionRepository;
    @Autowired private AlertRepository alertRepository;
    @Autowired private RevenueReportService revenueReportService;
    @Autowired private DashboardService dashboardService;

    @MockitoBean private EmailService emailService;

    private CompanyId companyA;
    private CompanyId companyB;
    private String tokenA;
    private String tokenB;

    private UUID stationA;
    private UUID stationB;
    private UUID completedA;
    private UUID activeA;
    private UUID completedB;
    private UUID activeB;
    private UUID orphanSession;
    private UUID alertA;
    private UUID alertB;
    private UUID orphanAlert;

    @BeforeEach
    void seed() {
        String stamp = UUID.randomUUID().toString().substring(0, 8);
        companyA = companyRepository.save(Company.create("76200001-" + stamp.charAt(0), "Energía A " + stamp,
                "ea-" + stamp + "@example.com")).getId();
        companyB = companyRepository.save(Company.create("76200002-" + stamp.charAt(1), "Energía B " + stamp,
                "eb-" + stamp + "@example.com")).getId();
        User adminA = userRepository.save(User.create("energia-a-" + stamp + "@example.com", "Admin A",
                "$2a$10$xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx", UserRole.ADMIN, companyA));
        User adminB = userRepository.save(User.create("energia-b-" + stamp + "@example.com", "Admin B",
                "$2a$10$xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx", UserRole.ADMIN, companyB));
        tokenA = jwtTokenProvider.generateToken(adminA.getId(), companyA, UserRole.ADMIN);
        tokenB = jwtTokenProvider.generateToken(adminB.getId(), companyB, UserRole.ADMIN);

        stationA = station(companyA.getValue(), "Estación A " + stamp);
        stationB = station(companyB.getValue(), "Estación B " + stamp);

        // Hoy, aunque el test corra poco después de medianoche (las métricas son del día).
        LocalDateTime twoHoursAgo = LocalDateTime.now().minusHours(2);
        if (twoHoursAgo.toLocalDate().isBefore(LocalDate.now())) {
            twoHoursAgo = LocalDate.now().atStartOfDay().plusSeconds(1);
        }
        // A: 10 kWh completada + 1 activa. B: 40 kWh completada + 1 activa.
        completedA = session(stationA, companyA.getValue(), "COMPLETED", twoHoursAgo, "0", "10");
        activeA = session(stationA, companyA.getValue(), "CHARGING", LocalDateTime.now().minusMinutes(10), "0", null);
        completedB = session(stationB, companyB.getValue(), "COMPLETED", twoHoursAgo, "0", "40");
        activeB = session(stationB, companyB.getValue(), "CHARGING", LocalDateTime.now().minusMinutes(5), "0", null);
        // Sesión huérfana anterior a V6 (sin empresa deducible): no la ve nadie.
        orphanSession = session(UUID.randomUUID(), null, "COMPLETED", twoHoursAgo, "0", "500");

        measurement(completedA, companyA.getValue(), "5");
        measurement(completedB, companyB.getValue(), "20");

        alertA = alert(stationA, companyA.getValue(), "Alerta de A " + stamp);
        alertB = alert(stationB, companyB.getValue(), "SECRETO DE B " + stamp);
        orphanAlert = alert(null, null, "Alerta de sistema " + stamp);
    }

    @Test
    void cargasRecientes_cadaEmpresaVeSoloLasSuyas() throws Exception {
        Set<String> idsA = ids(json("/api/v1/energy/charges?limit=50", tokenA));
        assertEquals(Set.of(completedA.toString(), activeA.toString()), idsA);

        Set<String> idsB = ids(json("/api/v1/energy/charges?limit=50", tokenB));
        assertEquals(Set.of(completedB.toString(), activeB.toString()), idsB);
    }

    @Test
    void alertas_cadaEmpresaVeSoloLasSuyas() throws Exception {
        String bodyA = body("/api/v1/energy/alerts", tokenA);
        assertEquals(Set.of(alertA.toString()), ids(objectMapper.readTree(bodyA)));
        assertFalse(bodyA.contains("SECRETO DE B"), "A ve alertas de B: " + bodyA);

        assertEquals(Set.of(alertB.toString()), ids(json("/api/v1/energy/alerts", tokenB)));
    }

    @Test
    void metricas_sumanSoloLaEnergiaDeLaPropiaEmpresa() throws Exception {
        JsonNode metricsA = json("/api/v1/energy/metrics", tokenA);
        assertEquals(10.0, metricsA.path("totalConsumptionKW").asDouble(), 0.001, metricsA.toString());
        assertEquals(1, metricsA.path("totalStations").asInt(), metricsA.toString());

        JsonNode metricsB = json("/api/v1/energy/metrics", tokenB);
        assertEquals(40.0, metricsB.path("totalConsumptionKW").asDouble(), 0.001, metricsB.toString());
    }

    @Test
    void reportesYPanel_soloLaPropiaEmpresa() {
        AtomicReference<RevenueReportService.RevenueData> revenueA = new AtomicReference<>();
        AtomicReference<Integer> stationsB = new AtomicReference<>();
        CompanyContext.runInCompanyContext(companyA,
                () -> revenueA.set(revenueReportService.getDailyRevenue(LocalDate.now())));
        CompanyContext.runInCompanyContext(companyB,
                () -> stationsB.set(dashboardService.getCurrentMetrics().getTotalStations()));

        assertEquals(1, revenueA.get().sessionCount(), "El reporte de A cuenta sesiones de otras empresas");
        assertEquals(0, new BigDecimal("10").compareTo(revenueA.get().totalEnergy()), revenueA.get().toString());
        assertEquals(1, stationsB.get(), "El panel de B cuenta estaciones de otras empresas");
    }

    @Test
    void repositorios_noDevuelvenFilasDeOtraEmpresaNiHuerfanas() {
        LocalDateTime from = LocalDateTime.now().minusDays(1);
        LocalDateTime to = LocalDateTime.now().plusMinutes(1);

        var completedOfA = sessionRepository.findCompletedBetween(companyA.getValue(), from, to);
        assertEquals(1, completedOfA.size());
        assertEquals(completedA, completedOfA.get(0).getSessionId().getValue());
        assertEquals(companyA.getValue(), completedOfA.get(0).getCompanyId());
        assertEquals(1, sessionRepository.countActiveByCompanyId(companyB.getValue()));

        assertTrue(alertRepository.findByIdAndCompanyId(AlertId.of(alertB), companyA.getValue()).isEmpty());
        assertTrue(alertRepository.findByIdAndCompanyId(AlertId.of(alertB), companyB.getValue()).isPresent());
        assertTrue(alertRepository.findActiveByCompanyId(companyA.getValue()).stream()
                .noneMatch(a -> a.getId().value().equals(orphanAlert)));
        assertTrue(sessionRepository.findRecentByCompanyId(companyA.getValue(), 50).stream()
                .noneMatch(s -> s.getSessionId().getValue().equals(orphanSession)));
    }

    @Test
    void sesionGuardada_llevaSuEmpresaASusMediciones() {
        LocalDateTime start = LocalDateTime.now().minusMinutes(20);
        ChargingSession session = ChargingSession.builder()
                .sessionId(SessionId.generate())
                .stationId(StationId.of(stationA))
                .chargerOcppId(OcppIdentifier.of("OCPP-P6"))
                .connectorId(ConnectorId.of(2))
                .userId(UUID.randomUUID())
                .companyId(companyA.getValue())
                .startedAt(start)
                .build();
        session.startCharging(EnergyMeasurement.of(BigDecimal.ZERO, start));
        session.recordEnergyMeasurement(EnergyMeasurement.of(new BigDecimal("2.5"), start.plusMinutes(5)));
        sessionRepository.save(session);

        UUID id = session.getSessionId().getValue();
        assertEquals(companyA.getValue(), jdbc.queryForObject(
                "select company_id from public.charging_sessions where id = ?", UUID.class, id));
        Integer withoutCompany = jdbc.queryForObject(
                "select count(*) from public.energy_measurements where session_id = ? and company_id is distinct from ?",
                Integer.class, id, companyA.getValue());
        Integer measurements = jdbc.queryForObject(
                "select count(*) from public.energy_measurements where session_id = ?", Integer.class, id);
        assertTrue(measurements > 0, "La medición no se guardó");
        assertEquals(0, withoutCompany, "Hay mediciones sin la empresa de su sesión");
        assertTrue(ids(jsonUnchecked("/api/v1/energy/charges?limit=50", tokenB)).stream().noneMatch(id.toString()::equals));
    }

    // ----------------------------------------------------------------------------

    private UUID station(UUID company, String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into public.charging_stations (id, active, company_id, created_at, name, status,
                    latitude, longitude, address, city, country)
                values (?, true, ?, now(), ?, 'OPERATIONAL', -33.43, -70.61, 'Av. Prueba 1', 'Santiago', 'CL')
                """, id, company, name);
        return id;
    }

    private UUID session(UUID station, UUID company, String status, LocalDateTime startedAt,
            String initialKwh, String finalKwh) {
        UUID id = UUID.randomUUID();
        boolean completed = "COMPLETED".equals(status);
        jdbc.update("""
                insert into public.charging_sessions (id, charger_ocpp_id, connector_number, started_at, ended_at,
                    initial_energy_kwh, final_energy_kwh, station_id, status, user_id, company_id)
                values (?, 'OCPP-P6', 1, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, Timestamp.valueOf(startedAt),
                completed ? Timestamp.valueOf(startedAt.plusHours(1)) : null,
                new BigDecimal(initialKwh), finalKwh != null ? new BigDecimal(finalKwh) : null,
                station, status, UUID.randomUUID(), company);
        return id;
    }

    private void measurement(UUID session, UUID company, String kwh) {
        jdbc.update("""
                insert into public.energy_measurements (energy_kwh, measured_at, session_id, company_id)
                values (?, now(), ?, ?)
                """, new BigDecimal(kwh), session, company);
    }

    private UUID alert(UUID station, UUID company, String message) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into public.energy_alerts (id, acknowledged, created_at, message, severity, station_id,
                    title, type, company_id)
                values (?, false, now(), ?, 'WARNING', ?, 'Alerta', 'STATION_OFFLINE', ?)
                """, id, message, station, company);
        return id;
    }

    private Set<String> ids(JsonNode array) {
        Set<String> ids = new HashSet<>();
        array.forEach(node -> ids.add(node.path("id").asText()));
        return ids;
    }

    private JsonNode jsonUnchecked(String url, String token) {
        try {
            return json(url, token);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private JsonNode json(String url, String token) throws Exception {
        return objectMapper.readTree(body(url, token));
    }

    private String body(String url, String token) throws Exception {
        return mockMvc.perform(get(url).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }
}
