package com.casrusil.siierpai.modules.compliance.application.service;

import com.casrusil.siierpai.modules.accounting.domain.model.AnomalyWarning;
import com.casrusil.siierpai.modules.compliance.application.port.out.ClaimablePurchaseQuery;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.model.PaymentStatus;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.test.BaseIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * V5-02 (D4): las alertas de acuse de recibo leídas con la consulta acotada dan exactamente
 * lo mismo que la versión anterior (todas las facturas de la empresa filtradas en memoria),
 * sobre un dataset grande generado aquí, y se mide el tiempo de ambas.
 *
 * <p>Tamaño: variable de entorno {@code D4_FACTURAS=N} (por omisión 5.000 facturas de la empresa consultada,
 * cada una con una línea, más 5.000 de otra empresa). Los tiempos quedan en
 * {@code build/reports/d4-acuse-recibo-rendimiento.txt}.</p>
 */
class AcuseReciboAlertRendimientoIntegrationTest extends BaseIntegrationTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);
    private static final int[] TYPES = {33, 34, 39, 43, 46, 61};
    private static final String[] STATUSES = {"PENDING", "PAID", "CANCELLED", null};

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate tx;
    @Autowired private InvoiceRepository invoiceRepository;
    @Autowired private ClaimablePurchaseQuery claimablePurchaseQuery;

    @Test
    void mismasAlertasQueAntesYMasRapido() throws IOException {
        String env = System.getenv("D4_FACTURAS");
        int size = env == null || env.isBlank() ? 5_000 : Integer.parseInt(env.trim());
        CompanyId company = CompanyId.random();
        CompanyId other = CompanyId.random();
        seed(company, size, 1);
        seed(other, size / 4, 2);
        jdbc.execute("analyze invoicing.invoices");
        jdbc.execute("analyze public.invoice_items");

        Clock clock = Clock.fixed(TODAY.atStartOfDay(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault());
        AcuseReciboAlertService nuevo = new AcuseReciboAlertService(claimablePurchaseQuery, clock);
        // Como en producción (open-in-view), las líneas se cargan dentro de la sesión.
        Supplier<List<AnomalyWarning>> antes = () -> tx.execute(s -> legacyAlerts(legacyLoad(company), TODAY));
        Supplier<List<AnomalyWarning>> despues = () -> nuevo.getPendingAlerts(company);

        // 1) Mismo resultado.
        List<Invoice> todasA = tx.execute(s -> legacyLoad(company));
        List<AnomalyWarning> esperado = legacyAlerts(todasA, TODAY);
        List<AnomalyWarning> obtenido = despues.get();
        assertThat(esperado).isNotEmpty();
        assertThat(obtenido).containsExactlyElementsOf(esperado);
        // La otra empresa tiene sus propias alertas, que no se mezclan.
        assertThat(nuevo.getPendingAlerts(other))
                .containsExactlyElementsOf(legacyAlerts(tx.execute(s -> legacyLoad(other)), TODAY))
                .doesNotContainAnyElementsOf(obtenido);
        // En varios días seguidos (cambia la ventana) también coinciden.
        int conAlertas = 0;
        for (int d = -10; d <= 10; d++) {
            LocalDate day = TODAY.plusDays(d);
            Clock c = Clock.fixed(day.atStartOfDay(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault());
            List<AnomalyWarning> nuevas = new AcuseReciboAlertService(claimablePurchaseQuery, c)
                    .getPendingAlerts(company);
            assertThat(nuevas).as("día %s", day).containsExactlyElementsOf(legacyAlerts(todasA, day));
            if (!nuevas.isEmpty()) conAlertas++;
        }
        assertThat(conAlertas).isGreaterThan(10);

        // 2) Tiempos.
        double[] tAntes = time(antes, 1, 5);
        double[] tDespues = time(despues, 5, 30);
        jdbc.execute("drop index invoicing.idx_invoices_company_tx_date");
        double[] tSinIndice;
        String planSinIndice;
        try {
            tSinIndice = time(despues, 5, 30);
            planSinIndice = plan(company);
        } finally {
            jdbc.execute("create index idx_invoices_company_tx_date on invoicing.invoices "
                    + "(company_id, transaction_type, date)");
            jdbc.execute("analyze invoicing.invoices");
        }
        String planConIndice = plan(company);

        String report = String.format("""
                D4 / V5-02 - alertas de acuse de recibo (PostgreSQL 15, Testcontainers)
                Facturas de la empresa consultada: %d (con 1 línea cada una); otra empresa: %d
                Alertas devueltas: %d (idénticas antes y después; también en 21 días seguidos)

                                                   mediana     mínimo     máximo   (ms)
                Antes  (findByCompanyId + memoria) %9.2f  %9.2f  %9.2f   (%d corridas)
                Después (consulta acotada + índice) %9.2f  %9.2f  %9.2f   (%d corridas)
                Después sin el índice V20          %9.2f  %9.2f  %9.2f   (%d corridas)

                Plan con índice:
                %s
                Plan sin índice:
                %s
                """, size, size / 4, obtenido.size(),
                tAntes[0], tAntes[1], tAntes[2], (int) tAntes[3],
                tDespues[0], tDespues[1], tDespues[2], (int) tDespues[3],
                tSinIndice[0], tSinIndice[1], tSinIndice[2], (int) tSinIndice[3],
                planConIndice, planSinIndice);
        System.out.println(report);
        Path out = Path.of("build", "reports", "d4-acuse-recibo-rendimiento.txt");
        Files.createDirectories(out.getParent());
        Files.writeString(out, report);

        assertThat(planConIndice).contains("idx_invoices_company_tx_date");
    }

    private void seed(CompanyId company, int n, long seed) {
        Random r = new Random(seed);
        List<Object[]> invoices = new ArrayList<>(n);
        List<Object[]> items = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            UUID id = UUID.randomUUID();
            // Tres años hacia atrás y algunos días a futuro; ~1 de cada 6 cae cerca de hoy.
            int back = r.nextInt(6) == 0 ? r.nextInt(16) - 2 : r.nextInt(1100);
            String name = switch (r.nextInt(4)) {
                case 0 -> null;
                case 1 -> " ";
                default -> "Proveedor " + r.nextInt(300) + " SpA";
            };
            invoices.add(new Object[] {id, company.value(), TYPES[r.nextInt(TYPES.length)], (long) i + 1,
                    "7" + (6000000 + r.nextInt(999999)) + "-" + r.nextInt(10), "76111111-6", name,
                    Date.valueOf(TODAY.minusDays(back)), new BigDecimal(1000 + r.nextInt(5_000_000)),
                    r.nextInt(3) == 0 ? "SALE" : "PURCHASE", STATUSES[r.nextInt(STATUSES.length)]});
            items.add(new Object[] {UUID.randomUUID(), id, "Ítem " + i});
        }
        jdbc.batchUpdate("insert into invoicing.invoices (id, company_id, type_code, folio, issuer_rut, "
                + "receiver_rut, business_name, date, total_amount, transaction_type, payment_status) "
                + "values (?,?,?,?,?,?,?,?,?,?,?)", invoices);
        jdbc.batchUpdate("insert into public.invoice_items (id, invoice_id, line_number, item_name, quantity, "
                + "price, amount) values (?,?,1,?,1,1000,1000)", items);
    }

    private static double[] time(Supplier<?> run, int warmup, int runs) {
        for (int i = 0; i < warmup; i++) run.get();
        double[] ms = new double[runs];
        for (int i = 0; i < runs; i++) {
            long t0 = System.nanoTime();
            run.get();
            ms[i] = (System.nanoTime() - t0) / 1_000_000.0;
        }
        Arrays.sort(ms);
        return new double[] {ms[runs / 2], ms[0], ms[runs - 1], runs};
    }

    private String plan(CompanyId company) {
        LocalDate from = TODAY.minusDays(AcuseReciboAlertService.CLAIM_DAYS);
        LocalDate to = TODAY.minusDays(AcuseReciboAlertService.CLAIM_DAYS - AcuseReciboAlertService.WARN_WHEN_DAYS_LEFT);
        return String.join("\n", jdbc.queryForList("explain analyze select type_code, folio, issuer_rut, "
                + "business_name, date from invoicing.invoices where company_id = ? and transaction_type = 'PURCHASE' "
                + "and date between ? and ? and type_code in (33,34,43,46) "
                + "and (payment_status is null or payment_status <> 'PAID') order by date, type_code, folio",
                String.class, company.value(), Date.valueOf(from), Date.valueOf(to)));
    }

    // ---- Versión anterior (integracion @ c8b940c), copiada tal cual para comparar ----

    private static final Set<InvoiceType> CLAIMABLE = Set.of(InvoiceType.FACTURA_ELECTRONICA,
            InvoiceType.FACTURA_NO_AFECTA_O_EXENTA_ELECTRONICA, InvoiceType.LIQUIDACION_FACTURA_ELECTRONICA,
            InvoiceType.FACTURA_COMPRA_ELECTRONICA);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd-MM-yyyy");

    private List<Invoice> legacyLoad(CompanyId companyId) {
        return invoiceRepository.findByCompanyId(companyId);
    }

    private static List<AnomalyWarning> legacyAlerts(List<Invoice> all, LocalDate today) {
        return all.stream()
                .filter(i -> i.getTransactionType() == TransactionType.PURCHASE && i.getDate() != null
                        && CLAIMABLE.contains(i.getType()) && i.getStatus() != PaymentStatus.PAID)
                .filter(i -> {
                    long left = legacyDaysLeft(i, today);
                    return left >= 0 && left <= 3;
                })
                // Antes solo por fecha (los empates quedaban en el orden de la base);
                // ahora la consulta desempata por tipo y folio.
                .sorted(Comparator.comparing(Invoice::getDate)
                        .thenComparing(i -> i.getType().getCode())
                        .thenComparing(Invoice::getFolio))
                .map(i -> legacyWarning(i, today))
                .toList();
    }

    private static long legacyDaysLeft(Invoice invoice, LocalDate today) {
        return ChronoUnit.DAYS.between(today, invoice.getDate().plusDays(8));
    }

    private static AnomalyWarning legacyWarning(Invoice invoice, LocalDate today) {
        long left = legacyDaysLeft(invoice, today);
        LocalDate deadline = invoice.getDate().plusDays(8);
        String supplier = invoice.getBusinessName() != null && !invoice.getBusinessName().isBlank()
                ? invoice.getBusinessName() + " (" + invoice.getIssuerRut() + ")"
                : invoice.getIssuerRut();
        String when = left == 0 ? "hoy" : left == 1 ? "mañana" : "en " + left + " días";
        String message = invoice.getType().getDescription() + " folio " + invoice.getFolio() + " de " + supplier
                + ", emitida el " + DATE.format(invoice.getDate()) + ": el plazo para reclamarla vence " + when
                + " (" + DATE.format(deadline) + "). Después queda aceptada (Ley 19.983).";
        AnomalyWarning.Severity severity = left <= 1 ? AnomalyWarning.Severity.CRITICAL
                : AnomalyWarning.Severity.WARNING;
        return new AnomalyWarning("ACUSE_RECIBO_VENCE", message, severity);
    }
}
