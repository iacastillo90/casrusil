package com.casrusil.siierpai.modules.dashboard;

import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.model.EntryType;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository;
import com.casrusil.siierpai.modules.invoicing.infrastructure.adapter.in.rest.DashboardMetricsDto;
import com.casrusil.siierpai.modules.treasury.application.service.OpenDocumentsService;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * "Facturas pendientes" del panel.
 * <ul>
 * <li>B8: con el dataset de la auditoría v4 decía "8 por $15.029.700" (5 ventas + 3 compras);
 * deben ser las 5 ventas: $10.507.700.</li>
 * <li>H6/B34: los folios 201 y 202 (emitidos, sin asiento porque el SII no los acepta) no
 * cuentan, igual que en la proyección de /treasury; se informan aparte.</li>
 * </ul>
 */
class DashboardPendingInvoicesTest {

    private final CompanyId company = CompanyId.random();
    private final InvoiceRepository invoiceRepository = mock(InvoiceRepository.class);
    private final AccountingEntryRepository entryRepository = mock(AccountingEntryRepository.class);

    private DashboardMetricsDto metrics(List<Invoice> invoices, List<Invoice> posted) {
        when(invoiceRepository.findByCompanyId(company)).thenReturn(invoices);
        when(entryRepository.findByCompanyId(company)).thenReturn(posted.stream().map(this::posting).toList());
        var receivables = new OpenDocumentsService(invoiceRepository, entryRepository).receivables(company);
        return DashboardMetricsDto.from(invoices, receivables);
    }

    @Test
    void facturasPendientesSoloCuentaVentas() {
        List<Invoice> invoices = List.of(
                sale(101, 1_190_000), sale(102, 2_975_000), sale(103, 416_500), sale(104, 4_998_000),
                sale(105, 928_200),
                purchase(5001, 1_428_000), purchase(5002, 714_000), purchase(5003, 2_380_000));

        DashboardMetricsDto metrics = metrics(invoices, invoices);

        assertThat(metrics.pendingCount()).isEqualTo(5);
        assertThat(metrics.pendingTotal()).isEqualTo(10_507_700d);
        assertThat(metrics.unpostedCount()).isZero();
    }

    @Test
    void b34_losFoliosSinAsientoNoCuentanComoPendientes() {
        List<Invoice> posted = List.of(
                sale(101, 1_190_000), sale(102, 2_975_000), sale(103, 416_500), sale(104, 4_998_000),
                sale(105, 928_200),
                purchase(5001, 1_428_000), purchase(5002, 714_000), purchase(5003, 2_380_000));
        List<Invoice> all = new ArrayList<>(posted);
        all.add(sale(201, 357_000));
        all.add(sale(202, 357_000));

        DashboardMetricsDto metrics = metrics(all, posted);

        assertThat(metrics.pendingCount()).isEqualTo(5);
        assertThat(metrics.pendingTotal()).isEqualTo(10_507_700d);
        assertThat(metrics.unpostedCount()).isEqualTo(2);
        assertThat(metrics.unpostedTotal()).isEqualTo(714_000d);
        // Las ventas del mes siguen contando los documentos emitidos, tengan o no asiento.
        assertThat(metrics.currentMonthCount()).isEqualTo(7);
    }

    @Test
    void elSaldoPendienteDescuentaLosPagosRegistrados() {
        Invoice f101 = sale(101, 1_190_000);
        Invoice f102 = sale(102, 2_975_000);
        List<Invoice> invoices = List.of(f101, f102);
        when(invoiceRepository.findByCompanyId(company)).thenReturn(invoices);
        BigDecimal paid = BigDecimal.valueOf(500_000);
        AccountingEntry payment = new AccountingEntry(company, LocalDate.now(), "Pago folio 101",
                f101.getId().toString(), "PAYMENT", null, null, null, null, "POSTED", List.of(
                        AccountingEntryLine.debit("110201", "Banco", paid),
                        AccountingEntryLine.credit("110501", "Clientes", paid)),
                EntryType.NORMAL);
        List<AccountingEntry> entries = new ArrayList<>(invoices.stream().map(this::posting).toList());
        entries.add(payment);
        when(entryRepository.findByCompanyId(company)).thenReturn(entries);

        var receivables = new OpenDocumentsService(invoiceRepository, entryRepository).receivables(company);
        DashboardMetricsDto metrics = DashboardMetricsDto.from(invoices, receivables);

        assertThat(metrics.pendingCount()).isEqualTo(2);
        assertThat(metrics.pendingTotal()).isEqualTo(3_665_000d);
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

    private Invoice sale(long folio, long total) {
        return invoice(folio, total, TransactionType.SALE, "76111111-1", "78333333-3");
    }

    private Invoice purchase(long folio, long total) {
        return invoice(folio, total, TransactionType.PURCHASE, "79444444-7", "76111111-1");
    }

    private Invoice invoice(long folio, long total, TransactionType type, String issuer, String receiver) {
        BigDecimal net = BigDecimal.valueOf(Math.round(total / 1.19));
        BigDecimal t = BigDecimal.valueOf(total);
        return Invoice.create(company, InvoiceType.FACTURA_ELECTRONICA, folio, issuer, receiver, "Contraparte",
                LocalDate.now(), net, t.subtract(net), t, BigDecimal.ZERO, BigDecimal.ZERO, Invoice.ORIGIN_SII, type,
                Collections.emptyList());
    }
}
