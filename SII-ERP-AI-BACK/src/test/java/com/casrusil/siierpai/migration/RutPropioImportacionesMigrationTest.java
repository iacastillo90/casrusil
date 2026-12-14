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
 * D3 (F08): {@code V22__rut_propio_importaciones.sql} reemplaza el literal
 * 'EMPRESA_PROPIA' por el RUT de la empresa, sin violar la clave única por emisor.
 *
 * <p>Si la migración se renumera antes del push, actualizar {@link #BEFORE} y {@link #AFTER}.</p>
 */
class RutPropioImportacionesMigrationTest {

    private static final String BEFORE = "21";
    private static final String AFTER = "22";
    private static final String OWN_RUT = "76555555-5";

    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("v21_test")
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
    void reemplazaElLiteralPorElRutDeLaEmpresa() throws Exception {
        migrateTo(BEFORE);
        UUID company = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        company(company, OWN_RUT);
        company(other, "77666666-6");

        UUID purchase = invoice(company, 33, 10, "78111111-1", "EMPRESA_PROPIA", "PURCHASE");
        UUID sale = invoice(company, 33, 20, "EMPRESA_PROPIA", "78222222-2", "SALE");
        // El folio 30 se importó dos veces: con el literal y luego con el RUT real.
        UUID duplicateOld = invoice(company, 33, 30, "EMPRESA_PROPIA", "78222222-2", "SALE");
        UUID duplicateNew = invoice(company, 33, 30, OWN_RUT, "78222222-2", "SALE");
        UUID untouched = invoice(other, 33, 10, "77666666-6", "78333333-3", "SALE");

        migrateTo(AFTER);

        assertRuts(purchase, "78111111-1", OWN_RUT);
        assertRuts(sale, OWN_RUT, "78222222-2");
        assertRuts(duplicateOld, "EMPRESA_PROPIA", "78222222-2");
        assertRuts(duplicateNew, OWN_RUT, "78222222-2");
        assertRuts(untouched, "77666666-6", "78333333-3");
    }

    private static void company(UUID id, String rut) throws Exception {
        try (PreparedStatement ps = connection.prepareStatement(
                "insert into sso.companies (id, created_at, email, is_active, razon_social, rut) "
                        + "values (?, now(), ?, true, ?, ?)")) {
            ps.setObject(1, id);
            ps.setString(2, "e-" + id + "@example.com");
            ps.setString(3, "Empresa " + rut);
            ps.setString(4, rut);
            ps.executeUpdate();
        }
    }

    private static UUID invoice(UUID company, int type, long folio, String issuer, String receiver, String tx)
            throws Exception {
        UUID id = UUID.randomUUID();
        try (PreparedStatement ps = connection.prepareStatement(
                "insert into invoicing.invoices (id, company_id, type_code, folio, issuer_rut, receiver_rut, date, "
                        + "due_date, total_amount, transaction_type, payment_status) "
                        + "values (?,?,?,?,?,?,?,?,?,?,?)")) {
            LocalDate date = LocalDate.of(2025, 9, 30);
            ps.setObject(1, id);
            ps.setObject(2, company);
            ps.setInt(3, type);
            ps.setLong(4, folio);
            ps.setString(5, issuer);
            ps.setString(6, receiver);
            ps.setObject(7, date);
            ps.setObject(8, date.plusDays(30));
            ps.setBigDecimal(9, new java.math.BigDecimal("119000"));
            ps.setString(10, tx);
            ps.setString(11, "PENDING");
            ps.executeUpdate();
        }
        return id;
    }

    private static void assertRuts(UUID id, String issuer, String receiver) throws Exception {
        try (PreparedStatement ps = connection.prepareStatement(
                "select issuer_rut, receiver_rut from invoicing.invoices where id = ?")) {
            ps.setObject(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                assertEquals(issuer, rs.getString(1), "emisor");
                assertEquals(receiver, rs.getString(2), "receptor");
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
