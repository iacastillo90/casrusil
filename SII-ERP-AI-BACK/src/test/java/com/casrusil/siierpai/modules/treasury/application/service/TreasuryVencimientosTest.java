package com.casrusil.siierpai.modules.treasury.application.service;

import com.casrusil.siierpai.modules.accounting.application.service.DefaultAccountResolver;
import com.casrusil.siierpai.modules.accounting.application.service.InvoiceDueDatePolicy;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.model.EntryType;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountRepository;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.accounting.domain.service.AccountingEntryService;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.model.PaymentStatus;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository;
import com.casrusil.siierpai.modules.treasury.domain.port.in.TreasuryAiPredictorUseCase.AiForecastReport;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * B28 (auditoría v5): la tesorería usa el vencimiento real (o emisión + plazo de pago)
 * y descuenta los pagos registrados. Datos: las facturas de la auditoría (ventas 101 a
 * 105 y compras 5001 a 5003, del 1 al 5 de diciembre de 2026), consultadas el 08-12.
 */
class TreasuryVencimientosTest {

    private final InvoiceRepository invoices = mock(InvoiceRepository.class);
    private final AccountingEntryService ledger = mock(AccountingEntryService.class);
    private final AccountRepository accounts = mock(AccountRepository.class);
    private final DefaultAccountResolver resolver = mock(DefaultAccountResolver.class);
    private final AccountingEntryRepository entries = mock(AccountingEntryRepository.class);
    private final CompanyId company = CompanyId.random();
    private final List<Invoice> docs = new ArrayList<>();
    private final List<AccountingEntry> payments = new ArrayList<>();
    private final List<Invoice> unposted = new ArrayList<>();

    @BeforeEach
    void setUp() {
        when(accounts.findByCode(any(), any())).thenReturn(Optional.empty());
        when(resolver.resolve(any(), any())).thenThrow(new IllegalStateException("sin cuenta"));
        when(invoices.findByCompanyId(company)).thenReturn(docs);
        // B34: cada documento tiene su asiento (source_document_id), salvo los de unposted.
        when(entries.findByCompanyId(company)).thenAnswer(inv -> {
            List<AccountingEntry> all = new ArrayList<>(payments);
            docs.stream().filter(d -> !unposted.contains(d)).forEach(d -> all.add(posting(d)));
            return all;
        });
        docs.add(doc(101, "2026-12-01", null, TransactionType.SALE, 1_190_000));
        docs.add(doc(102, "2026-12-02", null, TransactionType.SALE, 2_975_000));
        docs.add(doc(103, "2026-12-03", null, TransactionType.SALE, 416_500));
        docs.add(doc(104, "2026-12-04", null, TransactionType.SALE, 4_998_000));
        docs.add(doc(105, "2026-12-05", null, TransactionType.SALE, 928_200));
        docs.add(doc(5001, "2026-12-01", null, TransactionType.PURCHASE, 1_428_000));
        docs.add(doc(5002, "2026-12-03", null, TransactionType.PURCHASE, 714_000));
        docs.add(doc(5003, "2026-12-05", null, TransactionType.PURCHASE, 2_380_000));
    }

    private TreasuryAiPredictorServiceImpl service(int termDays) {
        Clock clock = Clock.fixed(LocalDate.parse("2026-12-08").atStartOfDay(ZoneId.systemDefault()).toInstant(),
                ZoneId.systemDefault());
        return new TreasuryAiPredictorServiceImpl(invoices, ledger, accounts, resolver, entries,
                new InvoiceDueDatePolicy(termDays), clock);
    }

    @Test
    void facturasDelMesSinVencimientoPropioNoEstanVencidas() {
        AiForecastReport r = service(30).predictCashFlow(company, 30);

        assertThat(r.overdueReceivables()).isEqualByComparingTo("0");
        assertThat(r.overduePayables()).isEqualByComparingTo("0");
        assertThat(r.riskAlerts()).noneMatch(a -> a.contains("vencidos"));
        // Todas vencen entre el 31-12 y el 04-01, dentro del horizonte de 30 días (07-01).
        assertThat(r.expectedInflows()).isEqualByComparingTo("10507700");
        assertThat(r.expectedOutflows()).isEqualByComparingTo("4522000");
        assertThat(r.dailyForecast()).filteredOn(p -> p.date().equals("2026-12-31"))
                .singleElement().satisfies(p -> {
                    assertThat(p.inflows()).isEqualByComparingTo("1190000");
                    assertThat(p.outflows()).isEqualByComparingTo("1428000");
                });
    }

    @Test
    void plazoDePagoConfiguradoYVencimientoDelDocumento() {
        // Con plazo de 5 días, 101 (01-12 → 06-12), 102 (→ 07-12) y 5001 (→ 06-12) ya vencieron.
        AiForecastReport corto = service(5).predictCashFlow(company, 30);
        assertThat(corto.overdueReceivables()).isEqualByComparingTo("4165000");
        assertThat(corto.overduePayables()).isEqualByComparingTo("1428000");

        // Un vencimiento propio del documento manda sobre el plazo.
        docs.add(doc(107, "2026-11-01", "2026-12-05", TransactionType.SALE, 100_000));
        AiForecastReport conVencido = service(30).predictCashFlow(company, 30);
        assertThat(conVencido.overdueReceivables()).isEqualByComparingTo("100000");
        assertThat(conVencido.riskAlerts()).anyMatch(a -> a.startsWith("1 documentos por cobrar vencidos"));
    }

    @Test
    void descuentaLosPagosRegistrados() {
        Invoice f101 = docs.get(0);
        Invoice f5001 = docs.get(5);
        // Pago parcial de 500.000 de la venta 101 y pago total de la compra 5001.
        payments.add(payment(f101, "110201", "110501", 500_000));
        payments.add(payment(f5001, "210101", "110201", 1_428_000));
        // Un asiento de otro tipo con la misma referencia no es un pago.
        payments.add(new AccountingEntry(company, LocalDate.parse("2026-12-06"), "Otro", f101.getId().toString(),
                "MANUAL", null, null, null, null, "POSTED", List.of(
                        AccountingEntryLine.debit("110101", "Caja", new BigDecimal("1")),
                        AccountingEntryLine.credit("4201", "Otros", new BigDecimal("1"))),
                EntryType.NORMAL));

        AiForecastReport r = service(30).predictCashFlow(company, 30);

        assertThat(r.expectedInflows()).isEqualByComparingTo("10007700");
        assertThat(r.expectedOutflows()).isEqualByComparingTo("3094000");
        assertThat(r.dailyForecast()).filteredOn(p -> p.date().equals("2026-12-31"))
                .singleElement().satisfies(p -> {
                    assertThat(p.inflows()).isEqualByComparingTo("690000");
                    assertThat(p.outflows()).isEqualByComparingTo("0");
                });
        assertThat(r.message()).contains("7 documentos abiertos");
    }

    @Test
    void b34_documentosSinAsientoNoSeProyectanYSeInformanAparte() {
        // Folios 201 y 202 emitidos por el sistema, aún sin aceptar por el SII (sin asiento).
        Invoice f201 = doc(201, "2026-12-08", null, TransactionType.SALE, 357_000);
        Invoice f202 = doc(202, "2026-12-08", null, TransactionType.SALE, 357_000);
        docs.add(f201);
        docs.add(f202);
        unposted.add(f201);
        unposted.add(f202);

        AiForecastReport r = service(30).predictCashFlow(company, 30);

        assertThat(r.expectedInflows()).isEqualByComparingTo("10507700");
        assertThat(r.unpostedReceivables()).isEqualByComparingTo("714000");
        assertThat(r.unpostedPayables()).isEqualByComparingTo("0");
        assertThat(r.unpostedDocuments()).isEqualTo(2);
        assertThat(r.message()).contains("8 documentos abiertos");
        assertThat(r.riskAlerts()).anyMatch(a -> a.startsWith("2 documentos sin contabilizar (por cobrar $714.000)"));
    }

    private AccountingEntry posting(Invoice invoice) {
        BigDecimal a = invoice.getTotalAmount();
        boolean sale = invoice.getTransactionType() == TransactionType.SALE;
        return new AccountingEntry(UUID.randomUUID(), company, invoice.getDate(), "Factura " + invoice.getFolio(),
                null, sale ? "SALE" : "PURCHASE", null, null, null, null, "POSTED",
                sale ? List.of(AccountingEntryLine.debit("110501", "Clientes", a), AccountingEntryLine.credit("4101", "Ventas", a))
                        : List.of(AccountingEntryLine.debit("5101", "Compras", a), AccountingEntryLine.credit("210101", "Proveedores", a)),
                EntryType.NORMAL, invoice.getId());
    }

    private AccountingEntry payment(Invoice invoice, String debit, String credit, long amount) {
        BigDecimal a = BigDecimal.valueOf(amount);
        return new AccountingEntry(company, LocalDate.parse("2026-12-07"), "Pago folio " + invoice.getFolio(),
                invoice.getId().toString(), "PAYMENT", invoice.getIssuerRut(), null, null, null, "POSTED",
                List.of(AccountingEntryLine.debit(debit, "Debe", a), AccountingEntryLine.credit(credit, "Haber", a)),
                EntryType.NORMAL);
    }

    private Invoice doc(long folio, String date, String due, TransactionType tx, long total) {
        LocalDate d = LocalDate.parse(date);
        boolean purchase = tx == TransactionType.PURCHASE;
        return new Invoice(UUID.randomUUID(), company, InvoiceType.FACTURA_ELECTRONICA, folio,
                purchase ? "79444444-7" : "76111111-6", purchase ? "76111111-6" : "78333333-3", "Contraparte", d,
                due == null ? null : LocalDate.parse(due), BigDecimal.valueOf(total), BigDecimal.ZERO,
                BigDecimal.valueOf(total), BigDecimal.ZERO, BigDecimal.ZERO, Invoice.ORIGIN_MANUAL, tx,
                PaymentStatus.PENDING, Collections.emptyList(), "CLP");
    }
}
