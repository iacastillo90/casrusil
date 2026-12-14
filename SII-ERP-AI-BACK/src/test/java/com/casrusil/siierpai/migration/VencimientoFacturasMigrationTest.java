package com.casrusil.siierpai.migration;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * B33: {@code V19__vencimiento_facturas.sql} recalcula el vencimiento de las facturas
 * existentes que lo tenían igual a la emisión (o nulo) contra PostgreSQL real.
 */
class VencimientoFacturasMigrationTest {

    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("v19_test")
            .withUsername("test")
            .withPassword("test");

    private static Connection connection;

    @BeforeAll
    static void start() throws Exception {
        POSTGRES.start();
        connection = DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
                POSTGRES.getPassword());
    }

    @AfterAll
    static void stop() throws Exception {
        if (connection != null) connection.close();
        POSTGRES.stop();
    }

    @Test
    void recalculaLosVencimientosIgualesALaEmision() throws Exception {
        migrateTo("18");
        UUID company = UUID.randomUUID();
        LocalDate issued = LocalDate.of(2026, 12, 1);

        UUID sameDay = insert(company, 33, 101, issued, issued);
        UUID nullDue = insert(company, 33, 102, issued, null);
        UUID fromDocument = insert(company, 33, 103, issued, issued.plusDays(45));
        UUID before = insert(company, 33, 104, issued, issued.minusDays(3));
        UUID boleta = insert(company, 39, 1, issued, issued);

        migrateTo("19");

        assertDue(sameDay, issued.plusDays(30), "PLAZO_LEGAL_30_DIAS");
        assertDue(nullDue, issued.plusDays(30), "PLAZO_LEGAL_30_DIAS");
        assertDue(fromDocument, issued.plusDays(45), "DOCUMENTO");
        assertDue(before, issued.plusDays(30), "PLAZO_LEGAL_30_DIAS");
        assertDue(boleta, issued, "CONTADO");
    }

    private static UUID insert(UUID company, int type, long folio, LocalDate date, LocalDate due) throws Exception {
        UUID id = UUID.randomUUID();
        try (PreparedStatement ps = connection.prepareStatement(
                "insert into invoicing.invoices (id, company_id, type_code, folio, issuer_rut, receiver_rut, date, "
                        + "due_date, total_amount, transaction_type, payment_status) "
                        + "values (?,?,?,?,?,?,?,?,?,?,?)")) {
            ps.setObject(1, id);
            ps.setObject(2, company);
            ps.setInt(3, type);
            ps.setLong(4, folio);
            ps.setString(5, "76111111-1");
            ps.setString(6, "78333333-3");
            ps.setObject(7, date);
            ps.setObject(8, due);
            ps.setBigDecimal(9, new java.math.BigDecimal("119000"));
            ps.setString(10, "SALE");
            ps.setString(11, "PENDING");
            ps.executeUpdate();
        }
        return id;
    }

    private static void assertDue(UUID id, LocalDate expected, String source) throws Exception {
        try (PreparedStatement ps = connection.prepareStatement(
                "select due_date, due_date_source from invoicing.invoices where id = ?")) {
            ps.setObject(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                assertEquals(expected, rs.getObject(1, LocalDate.class));
                assertEquals(source, rs.getString(2));
            }
        }
    }

    private static void migrateTo(String version) {
        Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration")
                .target(version)
                .load()
                .migrate();
    }
}
