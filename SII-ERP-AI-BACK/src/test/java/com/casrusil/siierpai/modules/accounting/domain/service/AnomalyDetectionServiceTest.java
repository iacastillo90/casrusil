package com.casrusil.siierpai.modules.accounting.domain.service;

import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.model.AnomalyWarning;
import com.casrusil.siierpai.modules.accounting.domain.model.EntryType;
import com.casrusil.siierpai.modules.accounting.domain.model.F29Report;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * B03 + F06: el pico de IVA y el de gastos se comparan con la historia real de la
 * empresa; sin historia se avisa "sin datos suficientes" y un error del repositorio
 * ya no se traga.
 */
class AnomalyDetectionServiceTest {

    private static final YearMonth PERIOD = YearMonth.of(2026, 11);

    private AccountingEntryRepository entries;
    private InvoiceRepository invoices;
    private AnomalyDetectionService service;
    private CompanyId company;

    @BeforeEach
    void setUp() {
        entries = mock(AccountingEntryRepository.class);
        invoices = mock(InvoiceRepository.class);
        service = new AnomalyDetectionService(invoices, entries);
        company = new CompanyId(UUID.randomUUID());
        when(entries.findByCompanyIdAndEntryDateBetween(eq(company), any(), any())).thenReturn(List.of());
        when(invoices.findByCompanyId(company)).thenReturn(List.of());
    }

    @Test
    void sinHistoriaDeIva_avisaSinDatos_yNoComparaContraUnPromedioFijo() {
        // Con el promedio fijo de $500.000, un débito de $800.000 era un "pico".
        List<AnomalyWarning> warnings = service.detectAnomalies(company, report("800000"));

        assertTrue(codes(warnings).contains(AnomalyDetectionService.VAT_SPIKE_NO_DATA), codes(warnings).toString());
        assertFalse(codes(warnings).contains("VAT_SPIKE"));
        AnomalyWarning noData = find(warnings, AnomalyDetectionService.VAT_SPIKE_NO_DATA);
        assertEquals(AnomalyWarning.Severity.INFO, noData.severity());
        assertTrue(noData.message().startsWith("Sin datos suficientes"), noData.message());
    }

    @Test
    void conHistoria_comparaContraElPromedioReal_conMontosEnClp() {
        // Octubre: débito 100.000; septiembre: 200.000; agosto sin asientos (no cuenta).
        vatMonth(YearMonth.of(2026, 10), "100000");
        vatMonth(YearMonth.of(2026, 9), "200000");

        // Promedio 150.000 → umbral 225.000.
        assertFalse(codes(service.detectAnomalies(company, report("220000"))).contains("VAT_SPIKE"));
        List<AnomalyWarning> spike = service.detectAnomalies(company, report("230000"));
        assertTrue(codes(spike).contains("VAT_SPIKE"));
        assertFalse(codes(spike).contains(AnomalyDetectionService.VAT_SPIKE_NO_DATA));
        String message = find(spike, "VAT_SPIKE").message();
        assertTrue(message.contains("$230.000") && message.contains("$150.000"), message);
    }

    @Test
    void elAsientoDeCierreNoCuentaComoHistoria() {
        YearMonth october = YearMonth.of(2026, 10);
        AccountingEntry closing = new AccountingEntry(company, october.atEndOfMonth(), "Cierre", null, "CLOSE",
                null, null, null, null, "POSTED",
                List.of(AccountingEntryLine.debit("210401", "IVA Débito", new BigDecimal("1")),
                        AccountingEntryLine.credit("390101", "Resultado", new BigDecimal("1"))),
                EntryType.CLOSING);
        when(entries.findByCompanyIdAndEntryDateBetween(company, october.atDay(1), october.atEndOfMonth()))
                .thenReturn(List.of(closing));

        assertTrue(codes(service.detectAnomalies(company, report("1"))).contains(
                AnomalyDetectionService.VAT_SPIKE_NO_DATA));
    }

    @Test
    void unErrorDelRepositorioYaNoSeTraga() {
        when(entries.findByCompanyIdAndEntryDateBetween(eq(company), any(), any()))
                .thenThrow(new IllegalStateException("base caída"));

        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> service.detectAnomalies(company, report("800000")));
        assertEquals("base caída", e.getMessage());
    }

    @Test
    void gastosSinHistoria_avisaSinDatos_enVezDeMarcarCualquierCompraComoPico() {
        when(invoices.findByCompanyId(company)).thenReturn(List.of(purchase(PERIOD.atDay(5), "1000")));

        List<AnomalyWarning> warnings = service.detectUnusualExpenses(company, PERIOD);

        assertEquals(List.of(AnomalyDetectionService.EXPENSE_SPIKE_NO_DATA), codes(warnings));
    }

    @Test
    void gastosConHistoria_comparaContraElPromedioReal() {
        // Octubre 100.000 y septiembre 300.000 → promedio 200.000, umbral 400.000.
        when(invoices.findByCompanyId(company)).thenReturn(List.of(
                purchase(LocalDate.of(2026, 10, 3), "100000"),
                purchase(LocalDate.of(2026, 9, 3), "300000"),
                purchase(PERIOD.atDay(10), "450000")));

        List<AnomalyWarning> warnings = service.detectUnusualExpenses(company, PERIOD);

        assertEquals(List.of("EXPENSE_SPIKE"), codes(warnings));
        assertTrue(warnings.get(0).message().contains("$450.000") && warnings.get(0).message().contains("$200.000"),
                warnings.get(0).message());
    }

    private void vatMonth(YearMonth month, String vat) {
        AccountingEntry sale = new AccountingEntry(company, month.atDay(10), "Venta", null, "INVOICE", null, null,
                null, null, "POSTED",
                List.of(AccountingEntryLine.debit("110301", "Clientes", new BigDecimal(vat)),
                        AccountingEntryLine.credit("210401", "IVA Débito", new BigDecimal(vat))),
                EntryType.SALE);
        when(entries.findByCompanyIdAndEntryDateBetween(company, month.atDay(1), month.atEndOfMonth()))
                .thenReturn(List.of(sale));
    }

    private Invoice purchase(LocalDate date, String net) {
        BigDecimal netAmount = new BigDecimal(net);
        return Invoice.create(company, InvoiceType.FACTURA_ELECTRONICA, 1L, "76000000-0", "77000000-0", date,
                netAmount, BigDecimal.ZERO, netAmount, Invoice.ORIGIN_MANUAL, TransactionType.PURCHASE, List.of());
    }

    private static F29Report report(String vatDebit) {
        return new F29Report(PERIOD, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                new BigDecimal(vatDebit), BigDecimal.ZERO, null, null, BigDecimal.ZERO, BigDecimal.ZERO, List.of(),
                List.of());
    }

    private static List<String> codes(List<AnomalyWarning> warnings) {
        return warnings.stream().map(AnomalyWarning::code).toList();
    }

    private static AnomalyWarning find(List<AnomalyWarning> warnings, String code) {
        return warnings.stream().filter(w -> w.code().equals(code)).findFirst().orElseThrow();
    }
}
