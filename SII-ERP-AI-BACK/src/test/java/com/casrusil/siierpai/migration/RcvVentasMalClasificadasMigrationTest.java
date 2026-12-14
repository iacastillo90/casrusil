package com.casrusil.siierpai.migration;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * D9: {@code V23__rcv_ventas_mal_clasificadas.sql} corrige las ventas del RCV que se
 * registraron como compras, y sus asientos, sin tocar compras reales, documentos con
 * pagos ni otras empresas.
 *
 * <p>Si la migración se renumera antes del push, actualizar {@link #BEFORE} y {@link #AFTER}.</p>
 */
class RcvVentasMalClasificadasMigrationTest {

    private static final String BEFORE = "22";
    private static final String AFTER = "23";
    private static final String OWN_RUT = "76555555-5";
    private static final String OTHER_RUT = "77666666-6";
    private static final String CLIENT = "78222222-2";
    private static final String SUPPLIER = "78111111-1";
    private static final LocalDate DATE = LocalDate.of(2026, 11, 5);

    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:15-alpine")
            .withDatabaseName("v23_test")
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
    void corrigeLasVentasRegistradasComoCompras_ySusAsientos() throws Exception {
        migrateTo(BEFORE);
        UUID company = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        company(company, OWN_RUT);
        company(other, OTHER_RUT);
        exec("insert into accounting.closed_periods (id, closed_at, closed_by, company_id, period, profit_loss) "
                + "values (gen_random_uuid(), now(), gen_random_uuid(), '" + company + "', '2026-10', 0)");

        // 1. Venta del RCV registrada como compra: la "emitió" la propia empresa (con puntos).
        UUID selfIssued = invoice(company, 33, 10, "76.555.555-5", OWN_RUT, "PURCHASE", "SII_SYNC", DATE,
                "100000", "19000", "119000");
        UUID selfIssuedEntry = purchaseEntry(company, selfIssued, 33, 10, "100000", "19000", "119000");

        // 2. Espejo de una venta ya emitida desde el sistema (el emisor de la "compra" es el cliente).
        UUID realSale = invoice(company, 33, 50, OWN_RUT, CLIENT, "SALE", "DTE_EMISSION", DATE,
                "100000", "19000", "119000");
        UUID mirror = invoice(company, 33, 50, "78.222.222-2", OWN_RUT, "PURCHASE", "SII_SYNC", DATE,
                "100000", "19000", "119000");
        UUID mirrorEntry = purchaseEntry(company, mirror, 33, 50, "100000", "19000", "119000");

        // 3. Compra real a un proveedor: no se toca.
        UUID purchase = invoice(company, 33, 10, SUPPLIER, OWN_RUT, "PURCHASE", "SII_SYNC", DATE,
                "100000", "19000", "119000");
        UUID purchaseEntry = purchaseEntry(company, purchase, 33, 10, "100000", "19000", "119000");

        // 4. Mal clasificada pero con un pago registrado: queda para revisión manual.
        UUID paid = invoice(company, 33, 11, OWN_RUT, OWN_RUT, "PURCHASE", "SII_SYNC", DATE,
                "100000", "19000", "119000");
        purchaseEntry(company, paid, 33, 11, "100000", "19000", "119000");
        exec("insert into accounting.accounting_entries (id, company_id, description, occurred_on, reference_id, "
                + "reference_type, type, version) values (gen_random_uuid(), '" + company + "', 'Pago', now(), '"
                + paid + "', 'PAYMENT', 'NORMAL', 0)");

        // 5. Nota de crédito en un período cerrado: se invierte el asiento y queda alerta F29.
        LocalDate closed = LocalDate.of(2026, 10, 20);
        UUID creditNote = invoice(company, 61, 12, OWN_RUT, OWN_RUT, "PURCHASE", "SII_SYNC", closed,
                "10000", "1900", "11900");
        UUID creditNoteEntry = purchaseEntry(company, creditNote, 61, 12, "10000", "1900", "11900");

        // 6. Otra empresa: su compra a la empresa del caso 1 es real.
        UUID otherPurchase = invoice(other, 33, 10, OWN_RUT, OTHER_RUT, "PURCHASE", "SII_SYNC", DATE,
                "100000", "19000", "119000");

        migrateTo(AFTER);

        // 1
        assertEquals("SALE", value("select transaction_type from invoicing.invoices where id = ?", selfIssued));
        assertEquals("SALE", value("select type from accounting.accounting_entries where id = ?", selfIssuedEntry));
        assertTrue(value("select description from accounting.accounting_entries where id = ?", selfIssuedEntry)
                .startsWith("Venta"));
        assertEquals(Map.of("110501", "D119000", "210401", "C19000", "410101", "C100000"), lines(selfIssuedEntry));

        // 2
        assertFalse(exists("select 1 from invoicing.invoices where id = ?", mirror));
        assertFalse(exists("select 1 from accounting.accounting_entries where id = ?", mirrorEntry));
        assertFalse(exists("select 1 from accounting.accounting_entry_lines where entry_id = ?", mirrorEntry));
        assertEquals("SALE", value("select transaction_type from invoicing.invoices where id = ?", realSale));

        // 3
        assertEquals("PURCHASE", value("select transaction_type from invoicing.invoices where id = ?", purchase));
        assertEquals(Map.of("110801", "D19000", "110601", "D100000", "210101", "C119000"), lines(purchaseEntry));

        // 4
        assertEquals("PURCHASE", value("select transaction_type from invoicing.invoices where id = ?", paid));

        // 5
        assertEquals("SALE", value("select transaction_type from invoicing.invoices where id = ?", creditNote));
        assertEquals(Map.of("110501", "C11900", "210401", "D1900", "410101", "D10000"), lines(creditNoteEntry));
        assertEquals("RCV_VENTA_RECLASIFICADA", value("select reason from accounting.f29_alerts "
                + "where company_id = ? and period_year = 2026 and period_month = 10 and invoice_folio = 12", company));
        assertFalse(exists("select 1 from accounting.f29_alerts where company_id = ? and invoice_folio = 10",
                company), "período abierto: sin alerta");

        // 6
        assertEquals("PURCHASE", value("select transaction_type from invoicing.invoices where id = ?", otherPurchase));

        // Las cuentas de venta existen para la empresa corregida.
        assertTrue(exists("select 1 from accounting.accounts where company_id = ? and code = '210401'", company));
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

    private static UUID invoice(UUID company, int type, long folio, String issuer, String receiver, String tx,
            String origin, LocalDate date, String net, String tax, String total) throws Exception {
        UUID id = UUID.randomUUID();
        try (PreparedStatement ps = connection.prepareStatement(
                "insert into invoicing.invoices (id, company_id, type_code, folio, issuer_rut, receiver_rut, date, "
                        + "due_date, net_amount, tax_amount, total_amount, transaction_type, payment_status, origin, "
                        + "business_name) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)")) {
            ps.setObject(1, id);
            ps.setObject(2, company);
            ps.setInt(3, type);
            ps.setLong(4, folio);
            ps.setString(5, issuer);
            ps.setString(6, receiver);
            ps.setObject(7, date);
            ps.setObject(8, date.plusDays(30));
            ps.setBigDecimal(9, new BigDecimal(net));
            ps.setBigDecimal(10, new BigDecimal(tax));
            ps.setBigDecimal(11, new BigDecimal(total));
            ps.setString(12, tx);
            ps.setString(13, "PENDING");
            ps.setString(14, origin);
            ps.setString(15, "Contraparte " + folio);
            ps.executeUpdate();
        }
        return id;
    }

    /** Asiento de compra como lo dejaba DocumentAccountingService (nota de crédito invertida). */
    private static UUID purchaseEntry(UUID company, UUID invoice, int type, long folio, String net, String tax,
            String total) throws Exception {
        UUID id = UUID.randomUUID();
        try (PreparedStatement ps = connection.prepareStatement(
                "insert into accounting.accounting_entries (id, company_id, description, occurred_on, reference_id, "
                        + "reference_type, document_type, document_number, status, tax_payer_id, type, version, "
                        + "source_document_id) values (?,?,?,now(),?,'INVOICE',?,?,'POSTED',?,'PURCHASE',0,?)")) {
            ps.setObject(1, id);
            ps.setObject(2, company);
            ps.setString(3, "Compra Factura N° " + folio + " — Contraparte " + folio);
            ps.setString(4, String.valueOf(folio));
            ps.setString(5, String.valueOf(type));
            ps.setString(6, String.valueOf(folio));
            ps.setString(7, "x");
            ps.setObject(8, invoice);
            ps.executeUpdate();
        }
        boolean nc = type == 61;
        line(id, "110801", nc ? "0" : tax, nc ? tax : "0");
        line(id, "110601", nc ? "0" : net, nc ? net : "0");
        line(id, "210101", nc ? total : "0", nc ? "0" : total);
        return id;
    }

    private static void line(UUID entry, String account, String debit, String credit) throws Exception {
        try (PreparedStatement ps = connection.prepareStatement(
                "insert into accounting.accounting_entry_lines (entry_id, account_code, debit, credit) values (?,?,?,?)")) {
            ps.setObject(1, entry);
            ps.setString(2, account);
            ps.setBigDecimal(3, new BigDecimal(debit));
            ps.setBigDecimal(4, new BigDecimal(credit));
            ps.executeUpdate();
        }
    }

    /** Cuenta → "D<monto>" o "C<monto>". */
    private static Map<String, String> lines(UUID entry) throws Exception {
        Map<String, String> result = new LinkedHashMap<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "select account_code, debit, credit from accounting.accounting_entry_lines where entry_id = ?")) {
            ps.setObject(1, entry);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    BigDecimal debit = rs.getBigDecimal(2);
                    BigDecimal credit = rs.getBigDecimal(3);
                    result.put(rs.getString(1), debit.signum() != 0
                            ? "D" + debit.stripTrailingZeros().toPlainString()
                            : "C" + credit.stripTrailingZeros().toPlainString());
                }
            }
        }
        return result;
    }

    private static String value(String sql, UUID id) throws Exception {
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setObject(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    private static boolean exists(String sql, UUID id) throws Exception {
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setObject(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    private static void exec(String sql) throws Exception {
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.executeUpdate();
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
