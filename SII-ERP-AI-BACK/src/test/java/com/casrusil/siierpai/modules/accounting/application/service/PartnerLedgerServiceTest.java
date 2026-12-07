package com.casrusil.siierpai.modules.accounting.application.service;

import com.casrusil.siierpai.modules.accounting.domain.dto.PartnerSummaryDTO;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.model.EntryType;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.model.PaymentStatus;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** B7: vencimiento real y abonos aplicados FIFO. */
class PartnerLedgerServiceTest {

    private final AccountingEntryRepository entries = mock(AccountingEntryRepository.class);
    private final InvoiceRepository invoices = mock(InvoiceRepository.class);
    private final CompanyId company = CompanyId.random();
    private static final String RUT = "78333333-3";

    private PartnerLedgerService serviceAt(String today) {
        Clock clock = Clock.fixed(LocalDate.parse(today).atStartOfDay(ZoneId.systemDefault()).toInstant(),
                ZoneId.systemDefault());
        return new PartnerLedgerService(entries, invoices, clock);
    }

    @Test
    void vencimientoDelDocumentoOPlazoLegalYAbonosFifo() {
        Invoice a = sale(1, "2026-10-01", null, 100_000);          // vence 31-10 (plazo legal)
        Invoice b = sale(2, "2026-11-01", "2026-12-20", 200_000);  // vence 20-12 (FchVenc del documento)
        Invoice c = sale(3, "2026-12-01", null, 300_000);          // vence 31-12
        when(invoices.findByCompanyId(company)).thenReturn(List.of(a, b, c));
        when(entries.findByCompanyId(company)).thenReturn(List.of(
                entryFor(a), entryFor(b), entryFor(c),
                // abono de 150.000: salda el documento 1 y 50.000 del 2
                new AccountingEntry(company, LocalDate.parse("2026-12-03"), "Pago cliente", null, "TREASURY", RUT,
                        "Cliente Uno Ltda", null, null, "POSTED", List.of(
                                AccountingEntryLine.debit("110201", "Banco", new BigDecimal("150000")),
                                AccountingEntryLine.credit("110501", "Clientes", new BigDecimal("150000"))),
                        EntryType.NORMAL)));

        PartnerSummaryDTO s = serviceAt("2026-12-07").getSummaries(company).get(0);
        assertThat(s.totalDebt()).isEqualByComparingTo("450000");
        assertThat(s.overdueDebt()).isEqualByComparingTo("0"); // el 1 está pagado; el 2 vence el 20-12
        assertThat(s.pendingInvoices()).isEqualTo(2);
        assertThat(s.nextDueDate()).isEqualTo(LocalDate.parse("2026-12-20"));

        PartnerSummaryDTO later = serviceAt("2026-12-21").getSummaries(company).get(0);
        assertThat(later.overdueDebt()).isEqualByComparingTo("150000");
    }

    @Test
    void documentoSinAsientoNoEntra() {
        Invoice a = sale(1, "2026-12-01", null, 100_000);
        Invoice sinAsiento = sale(2, "2026-12-02", null, 999_000);
        when(invoices.findByCompanyId(company)).thenReturn(List.of(a, sinAsiento));
        when(entries.findByCompanyId(company)).thenReturn(List.of(entryFor(a)));

        List<PartnerSummaryDTO> all = serviceAt("2026-12-07").getSummaries(company);
        assertThat(all).singleElement().satisfies(s -> {
            assertThat(s.totalDebt()).isEqualByComparingTo("100000");
            assertThat(s.partnerType()).isEqualTo("CUSTOMER");
        });
    }

    private Invoice sale(long folio, String date, String due, long total) {
        LocalDate d = LocalDate.parse(date);
        return new Invoice(UUID.randomUUID(), company, InvoiceType.FACTURA_ELECTRONICA, folio, "76111111-1", RUT,
                "Cliente Uno Ltda", d, due == null ? null : LocalDate.parse(due), BigDecimal.valueOf(total),
                BigDecimal.ZERO, BigDecimal.valueOf(total), BigDecimal.ZERO, BigDecimal.ZERO, Invoice.ORIGIN_SII,
                TransactionType.SALE, PaymentStatus.PENDING, Collections.emptyList(), "CLP");
    }

    private AccountingEntry entryFor(Invoice inv) {
        BigDecimal t = inv.getTotalAmount();
        return new AccountingEntry(UUID.randomUUID(), company, inv.getDate(), "Venta " + inv.getFolio(),
                String.valueOf(inv.getFolio()), "INVOICE", RUT, "Cliente Uno Ltda", "33",
                String.valueOf(inv.getFolio()), "POSTED", List.of(
                        AccountingEntryLine.debit("110501", "Clientes", t),
                        AccountingEntryLine.credit("410101", "Ventas", t)),
                EntryType.SALE, inv.getId());
    }
}
