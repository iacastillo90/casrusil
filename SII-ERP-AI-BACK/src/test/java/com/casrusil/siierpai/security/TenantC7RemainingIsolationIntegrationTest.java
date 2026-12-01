package com.casrusil.siierpai.security;

import com.casrusil.siierpai.modules.energy.application.service.maintenance.MaintenanceService;
import com.casrusil.siierpai.modules.energy.domain.model.StationId;
import com.casrusil.siierpai.modules.energy.domain.model.maintenance.MaintenanceRecord;
import com.casrusil.siierpai.modules.energy.domain.model.maintenance.MaintenanceStatus;
import com.casrusil.siierpai.modules.energy.domain.model.maintenance.MaintenanceType;
import com.casrusil.siierpai.modules.financial_shield.domain.port.out.GreenSupplierRepository;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository;
import com.casrusil.siierpai.modules.invoicing.infrastructure.persistence.repository.InvoiceJpaRepository;
import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import com.casrusil.siierpai.modules.sustainability.infrastructure.persistence.entity.SustainabilityRecordEntity;
import com.casrusil.siierpai.modules.sustainability.infrastructure.persistence.repository.SustainabilityRecordRepository;
import com.casrusil.siierpai.shared.domain.exception.ResourceNotFoundException;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.mail.EmailService;
import com.casrusil.siierpai.shared.test.BaseIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * C7 / P6 (AUDITORIA-FRONT-3): maintenance_records, fs_green_suppliers y
 * sustainability_records tienen company_id y toda lectura filtra por él. Dos empresas
 * reales; ninguna ve los datos de la otra. Incluye el backfill de la migración.
 */
@Transactional
class TenantC7RemainingIsolationIntegrationTest extends BaseIntegrationTest {

    /** Nombre provisional: se renumera antes del push junto con la migración. */
    private static final String C7_MIGRATION = "db/migration/V8__c7_mantenciones_verdes_sostenibilidad.sql";

    @Autowired private JdbcTemplate jdbc;
    @Autowired private DataSource dataSource;
    @Autowired private CompanyRepository companyRepository;
    @Autowired private MaintenanceService maintenanceService;
    @Autowired private GreenSupplierRepository greenSupplierRepository;
    @Autowired private InvoiceRepository invoiceRepository;
    @Autowired private InvoiceJpaRepository invoiceJpaRepository;
    @Autowired private SustainabilityRecordRepository sustainabilityRepository;

    @MockitoBean private EmailService emailService;

    private UUID companyA;
    private UUID companyB;
    private UUID stationA;
    private UUID stationB;

    @BeforeEach
    void seed() {
        String stamp = UUID.randomUUID().toString().substring(0, 8);
        companyA = companyRepository.save(Company.create("76300001-" + stamp.charAt(0), "C7 A " + stamp,
                "c7a-" + stamp + "@example.com")).getId().getValue();
        companyB = companyRepository.save(Company.create("76300002-" + stamp.charAt(1), "C7 B " + stamp,
                "c7b-" + stamp + "@example.com")).getId().getValue();
        stationA = station(companyA, "Estación A " + stamp);
        stationB = station(companyB, "Estación B " + stamp);
    }

    // ---------------------------------------------------------------- mantenciones

    @Test
    void mantenciones_cadaEmpresaVeYOperaSoloLasSuyas() {
        LocalDateTime tomorrow = LocalDateTime.now().plusDays(1);
        MaintenanceRecord a = maintenanceService.scheduleMaintenance(companyA, StationId.of(stationA),
                MaintenanceType.PREVENTIVE, tomorrow, "Revisión A");
        MaintenanceRecord b = maintenanceService.scheduleMaintenance(companyB, StationId.of(stationB),
                MaintenanceType.PREVENTIVE, tomorrow, "SECRETO B");
        assertEquals(companyA, a.getCompanyId());

        assertEquals(Set.of(a.getId()), ids(maintenanceService.getUpcomingMaintenance(companyA, 7)));
        assertEquals(Set.of(b.getId()), ids(maintenanceService.getUpcomingMaintenance(companyB, 7)));
        assertEquals(Set.of(a.getId()),
                ids(maintenanceService.getMaintenanceByStatus(companyA, MaintenanceStatus.SCHEDULED)));
        assertTrue(maintenanceService.getMaintenanceHistory(companyA, StationId.of(stationB)).isEmpty(),
                "A no ve el historial de una estación de B");
        assertEquals(0, maintenanceService.getMaintenanceSummary(companyA, StationId.of(stationB))
                .totalMaintenanceCount());

        // A no puede iniciar, completar ni cancelar una mantención de B: se comporta como inexistente.
        assertThrows(ResourceNotFoundException.class,
                () -> maintenanceService.startMaintenance(companyA, b.getId(), "Técnico A"));
        assertThrows(ResourceNotFoundException.class,
                () -> maintenanceService.cancelMaintenance(companyA, b.getId(), "no"));
        // Ni agendar en una estación de B.
        assertThrows(ResourceNotFoundException.class, () -> maintenanceService.scheduleMaintenance(companyA,
                StationId.of(stationB), MaintenanceType.CORRECTIVE, tomorrow, "intruso"));
    }

    @Test
    void mantencionesVencidas_soloDeLaEmpresa() {
        UUID overdueA = maintenanceRow(stationA, companyA, LocalDateTime.now().minusDays(2));
        maintenanceRow(stationB, companyB, LocalDateTime.now().minusDays(2));
        maintenanceRow(stationB, null, LocalDateTime.now().minusDays(2)); // huérfana: nadie la ve

        Set<UUID> seenByA = maintenanceService.getOverdueMaintenance(companyA).stream()
                .map(r -> r.getId().getValue())
                .collect(Collectors.toSet());
        assertEquals(Set.of(overdueA), seenByA);
    }

    // ---------------------------------------------------------------- proveedores verdes

    @Test
    void proveedoresVerdes_soloLosDeLaEmpresa() {
        greenSupplier(companyA, "Solar de A", "ENERGIA");
        greenSupplier(companyB, "Eólica de B", "ENERGIA");
        greenSupplier(null, "Global previo", "TRANSPORTE");

        assertEquals(Optional.of("Solar de A"),
                greenSupplierRepository.findGreenAlternativeByCategory(new CompanyId(companyA), "energia"));
        assertEquals(Optional.of("Eólica de B"),
                greenSupplierRepository.findGreenAlternativeByCategory(new CompanyId(companyB), "ENERGIA"));
        assertEquals(Optional.empty(),
                greenSupplierRepository.findGreenAlternativeByCategory(new CompanyId(companyA), "TRANSPORTE"));
    }

    // ---------------------------------------------------------------- sostenibilidad

    @Test
    void registrosDeSostenibilidad_seGuardanConLaEmpresaYSeSumanPorEmpresa() {
        record(companyA, 10L, "100.00");
        record(companyB, 20L, "900.00");

        LocalDateTime from = LocalDateTime.now().minusDays(1);
        LocalDateTime to = LocalDateTime.now().plusDays(1);
        assertEquals(0, new BigDecimal("100.00").compareTo(
                sustainabilityRepository.sumCarbonFootprintBetween(companyA, from, to)));
        assertEquals(0, new BigDecimal("900.00").compareTo(
                sustainabilityRepository.sumCarbonFootprintBetween(companyB, from, to)));
        List<Object[]> topA = sustainabilityRepository.findTopEmittingCategoriesBetween(companyA, from, to);
        assertEquals(1, topA.size());
    }

    // ---------------------------------------------------------------- backfill

    @Test
    void migracion_rellenaLaEmpresaDesdeLaEstacionYLaFactura() throws Exception {
        UUID maintA = maintenanceRow(stationA, null, LocalDateTime.now().plusDays(3));
        UUID maintOrphan = maintenanceRow(UUID.randomUUID(), null, LocalDateTime.now().plusDays(3));
        UUID recB = record(companyB, 30L, "5.00");
        jdbc.update("update sustainability.sustainability_records set company_id = null where id = ?", recB);

        // Conexión de la transacción del test (no se cierra aquí): la migración es idempotente.
        Connection connection = org.springframework.jdbc.datasource.DataSourceUtils.getConnection(dataSource);
        ScriptUtils.executeSqlScript(connection, new ClassPathResource(C7_MIGRATION));

        assertEquals(companyA, companyOf("public.maintenance_records", maintA));
        assertNull(companyOf("public.maintenance_records", maintOrphan), "sin estación no hay empresa deducible");
        assertEquals(companyB, companyOf("sustainability.sustainability_records", recB));
    }

    // ------------------------------------------------------------------

    private static Set<Object> ids(List<MaintenanceRecord> records) {
        return records.stream().map(MaintenanceRecord::getId).collect(Collectors.toSet());
    }

    private UUID station(UUID company, String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into public.charging_stations (id, active, company_id, created_at, name, status,
                    latitude, longitude, address, city, country)
                values (?, true, ?, now(), ?, 'OPERATIONAL', -33.43, -70.61, 'Av. Prueba 1', 'Santiago', 'CL')
                """, id, company, name);
        return id;
    }

    private UUID maintenanceRow(UUID station, UUID company, LocalDateTime scheduled) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into public.maintenance_records (id, created_at, description, scheduled_date, station_id,
                    status, maintenance_type, updated_at, company_id)
                values (?, now(), 'Mantención', ?, ?, 'SCHEDULED', 'PREVENTIVE', now(), ?)
                """, id, Timestamp.valueOf(scheduled), station, company);
        return id;
    }

    private void greenSupplier(UUID company, String name, String category) {
        jdbc.update("insert into public.fs_green_suppliers (id, category, certification_level, name, company_id)"
                + " values (?, ?, 'GOLD', ?, ?)", UUID.randomUUID(), category, name, company);
    }

    private UUID record(UUID company, long folio, String kg) {
        Invoice invoice = invoiceRepository.save(Invoice.create(new CompanyId(company),
                InvoiceType.FACTURA_ELECTRONICA, folio, "76000002-2", "11111111-1", LocalDate.now(),
                new BigDecimal("100"), new BigDecimal("19"), new BigDecimal("119"), List.of()));
        UUID id = UUID.randomUUID();
        sustainabilityRepository.saveAndFlush(new SustainabilityRecordEntity(id,
                invoiceJpaRepository.findById(invoice.getId()).orElseThrow(), new BigDecimal(kg), "Combustibles",
                0.9));
        assertEquals(company, companyOf("sustainability.sustainability_records", id),
                "el registro nuevo se guarda con la empresa de su factura");
        return id;
    }

    private UUID companyOf(String table, UUID id) {
        return jdbc.queryForObject("select company_id from " + table + " where id = ?", UUID.class, id);
    }
}
