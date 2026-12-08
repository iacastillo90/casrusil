package com.casrusil.siierpai.modules.accounting.application.service;

import com.casrusil.siierpai.modules.accounting.domain.dto.PartnerSummaryDTO;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.model.EntryType;
import com.casrusil.siierpai.modules.accounting.domain.model.PartnerType;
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

/**
 * Auditoría v5 (F29 de la pantalla): un RUT es cliente o proveedor por el lado de la
 * cuenta en que tiene saldo (1105xx o 2101xx), no por aparecer en un asiento.
 */
class PartnerLedgerLadoCuentaTest {

    private static final String PROVEEDOR_SUR = "79444444-7";
    private static final String CLIENTE_UNO = "78333333-3";

    private final AccountingEntryRepository entries = mock(AccountingEntryRepository.class);
    private final InvoiceRepository invoices = mock(InvoiceRepository.class);
    private final CompanyId company = CompanyId.random();

    private PartnerLedgerService service() {
        Clock clock = Clock.fixed(LocalDate.parse("2026-12-08").atStartOfDay(ZoneId.systemDefault()).toInstant(),
                ZoneId.systemDefault());
        return new PartnerLedgerService(entries, invoices, clock);
    }

    @Test
    void rutSoloProveedorApareceSoloComoProveedor() {
        Invoice compra = invoice(5001, PROVEEDOR_SUR, "Proveedor Sur SA", TransactionType.PURCHASE, 1_428_000);
        Invoice venta = invoice(101, CLIENTE_UNO, "Cliente Uno Ltda", TransactionType.SALE, 1_190_000);
        when(invoices.findByCompanyId(company)).thenReturn(List.of(compra, venta));
        when(entries.findByCompanyId(company)).thenReturn(List.of(
                new AccountingEntry(UUID.randomUUID(), company, compra.getDate(), "Compra 5001", "5001", "INVOICE",
                        PROVEEDOR_SUR, "Proveedor Sur SA", "33", "5001", "POSTED", List.of(
                                AccountingEntryLine.debit("110399", "Existencias por Clasificar",
                                        new BigDecimal("1200000")),
                                AccountingEntryLine.debit("110801", "IVA Crédito Fiscal", new BigDecimal("228000")),
                                AccountingEntryLine.credit("210101", "Proveedores", new BigDecimal("1428000"))),
                        EntryType.PURCHASE, compra.getId()),
                new AccountingEntry(UUID.randomUUID(), company, venta.getDate(), "Venta 101", "101", "INVOICE",
                        CLIENTE_UNO, "Cliente Uno Ltda", "33", "101", "POSTED", List.of(
                                AccountingEntryLine.debit("110501", "Clientes", new BigDecimal("1190000")),
                                AccountingEntryLine.credit("410101", "Ventas", new BigDecimal("1000000")),
                                AccountingEntryLine.credit("210401", "IVA Débito Fiscal", new BigDecimal("190000"))),
                        EntryType.SALE, venta.getId()),
                // El RUT del proveedor aparece en un asiento que no toca cuentas corrientes:
                // no lo convierte en cliente.
                new AccountingEntry(company, LocalDate.parse("2026-12-04"), "Anticipo en caja", null, "TREASURY",
                        PROVEEDOR_SUR, "Proveedor Sur SA", null, null, "POSTED", List.of(
                                AccountingEntryLine.debit("110101", "Caja", new BigDecimal("10000")),
                                AccountingEntryLine.credit("4201", "Otros ingresos", new BigDecimal("10000"))),
                        EntryType.NORMAL)));

        List<PartnerSummaryDTO> customers = service().getSummaries(company, PartnerType.CUSTOMER);
        List<PartnerSummaryDTO> suppliers = service().getSummaries(company, PartnerType.SUPPLIER);

        assertThat(customers).extracting(PartnerSummaryDTO::rut).containsExactly(CLIENTE_UNO);
        assertThat(suppliers).singleElement().satisfies(s -> {
            assertThat(s.rut()).isEqualTo(PROVEEDOR_SUR);
            assertThat(s.partnerType()).isEqualTo("SUPPLIER");
            assertThat(s.totalDebt()).isEqualByComparingTo("1428000");
            assertThat(s.nextDueDate()).isEqualTo(LocalDate.parse("2026-12-31"));
        });
        assertThat(service().getSummaries(company))
                .filteredOn(s -> s.rut().equals(PROVEEDOR_SUR))
                .extracting(PartnerSummaryDTO::partnerType)
                .containsExactly("SUPPLIER");
    }

    private Invoice invoice(long folio, String counterpart, String name, TransactionType tx, long total) {
        boolean purchase = tx == TransactionType.PURCHASE;
        LocalDate d = LocalDate.parse("2026-12-01");
        return new Invoice(UUID.randomUUID(), company, InvoiceType.FACTURA_ELECTRONICA, folio,
                purchase ? counterpart : "76111111-6", purchase ? "76111111-6" : counterpart, name, d, null,
                BigDecimal.valueOf(total), BigDecimal.ZERO, BigDecimal.valueOf(total), BigDecimal.ZERO,
                BigDecimal.ZERO, Invoice.ORIGIN_MANUAL, tx, PaymentStatus.PENDING, Collections.emptyList(), "CLP");
    }
}
