package com.casrusil.siierpai.modules.accounting.application.service;

import com.casrusil.siierpai.modules.accounting.domain.dto.IncomeStatementReportDTO;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.model.EntryType;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountRepository;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Auditoría v5 (F28): el estado de resultados con el dataset de la auditoría cuadra con
 * el cálculo a mano del informe. El margen neto es el estándar (sobre ventas): con costo
 * de ventas 0 da 104,94%, y la advertencia de costo de ventas lo explica.
 *
 * <pre>
 * Ingresos operacionales (410101)   8.930.000  (folios 101 a 106)
 * (−) Costo de ventas (51)                  0  (las compras quedaron en 110399)
 * = Utilidad bruta                  8.930.000  margen bruto 100,00%
 * (−) Gastos de operación (5299)       58.490  (45.990 + 12.500)
 * = Resultado operacional           8.871.510  margen operacional 99,35%
 * (+) Ingresos no operacionales       500.000  (4201, aporte de caja)
 * = Utilidad neta                   9.371.510  margen neto 9.371.510 / 8.930.000 = 104,94%
 * </pre>
 */
class EstadoResultadosAuditoria5Test {

    private final AccountingEntryRepository entryRepo = mock(AccountingEntryRepository.class);
    private final AccountRepository accountRepo = mock(AccountRepository.class);
    private final AiFinancialAnalyst ai = mock(AiFinancialAnalyst.class);
    private final CompanyId company = CompanyId.random();

    @Test
    void cuadraConElCalculoAMano() throws Exception {
        List<AccountingEntry> entries = new ArrayList<>();
        long[][] ventas = { { 101, 1_000_000 }, { 102, 2_500_000 }, { 103, 350_000 }, { 104, 4_200_000 },
                { 105, 780_000 }, { 106, 100_000 } };
        for (long[] v : ventas) {
            BigDecimal neto = BigDecimal.valueOf(v[1]);
            BigDecimal iva = neto.multiply(new BigDecimal("0.19"));
            entries.add(entry("Venta " + v[0], EntryType.SALE,
                    AccountingEntryLine.debit("110501", "Clientes", neto.add(iva)),
                    AccountingEntryLine.credit("410101", "Ventas Nacionales", neto),
                    AccountingEntryLine.credit("210401", "IVA Débito Fiscal", iva)));
        }
        for (long neto : new long[] { 1_200_000, 600_000, 2_000_000 }) {
            BigDecimal n = BigDecimal.valueOf(neto);
            BigDecimal iva = n.multiply(new BigDecimal("0.19"));
            entries.add(entry("Compra", EntryType.PURCHASE,
                    AccountingEntryLine.debit("110399", "Existencias por Clasificar", n),
                    AccountingEntryLine.debit("110801", "IVA Crédito Fiscal", iva),
                    AccountingEntryLine.credit("210101", "Proveedores", n.add(iva))));
        }
        entries.add(entry("Aporte de caja chica", EntryType.NORMAL,
                AccountingEntryLine.debit("110101", "Caja", new BigDecimal("500000")),
                AccountingEntryLine.credit("4201", "Otros Ingresos", new BigDecimal("500000"))));
        entries.add(entry("Útiles de oficina", EntryType.NORMAL,
                AccountingEntryLine.debit("5299", "Gastos por Clasificar", new BigDecimal("45990")),
                AccountingEntryLine.credit("110101", "Caja", new BigDecimal("45990"))));
        entries.add(entry("Movilización", EntryType.NORMAL,
                AccountingEntryLine.debit("5299", "Gastos por Clasificar", new BigDecimal("12500")),
                AccountingEntryLine.credit("110101", "Caja", new BigDecimal("12500"))));

        when(entryRepo.findByCompanyIdAndEntryDateBetween(any(), any(), any())).thenReturn(entries);
        when(accountRepo.findAll(any())).thenReturn(List.of());
        when(ai.generateExecutiveSummary(any())).thenReturn("ok");

        ReportingService service = new ReportingService(entryRepo, accountRepo, ai);
        IncomeStatementReportDTO r = ScopedValue.where(CompanyContext.COMPANY_ID, company)
                .call(() -> service.generateIncomeStatement(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)));

        assertThat(r.totalRevenue()).isEqualByComparingTo("8930000");
        assertThat(r.totalCostOfSales()).isEqualByComparingTo("0");
        assertThat(r.grossProfit()).isEqualByComparingTo("8930000");
        assertThat(r.totalOperatingExpenses()).isEqualByComparingTo("58490");
        assertThat(r.operatingIncome()).isEqualByComparingTo("8871510");
        assertThat(r.nonOperatingIncome()).isEqualByComparingTo("500000");
        assertThat(r.netIncome()).isEqualByComparingTo("9371510");
        // La cascada cierra: bruta − gastos + no operacionales = neta.
        assertThat(r.grossProfit().subtract(r.totalOperatingExpenses()).add(r.nonOperatingIncome()))
                .isEqualByComparingTo(r.netIncome());

        assertThat(r.grossMargin()).isEqualByComparingTo("100.00");
        assertThat(r.operatingMargin()).isEqualByComparingTo("99.35");
        assertThat(r.netIncomeMargin()).isEqualByComparingTo("104.94");

        // El aporte de caja no aparece entre los ingresos operacionales.
        assertThat(r.revenueBreakdown()).extracting(IncomeStatementReportDTO.CategoryBreakdown::accountName)
                .containsExactly("Ventas Nacionales");
        assertThat(r.nonOperatingBreakdown()).singleElement()
                .satisfies(b -> assertThat(b.amount()).isEqualByComparingTo("500000"));
        assertThat(r.warnings()).anyMatch(w -> w.contains("$3.800.000"));
        assertThat(r.warnings()).anyMatch(w -> w.contains("$500.000"));
    }

    /**
     * Con el aporte a caja chica registrado como TRASPASO_BANCO (D Caja / H Banco), como
     * decidió el contador, el margen neto con la fórmula estándar queda bajo 100%:
     * 8.871.510 / 8.930.000 = 99,35%. Un ingreso a 4299 se muestra aparte con advertencia.
     */
    @Test
    void conElAporteComoTraspasoElMargenNetoQuedaBajo100() throws Exception {
        List<AccountingEntry> entries = new ArrayList<>(datasetSinAporte());
        entries.add(entry("Aporte de caja chica", EntryType.NORMAL,
                AccountingEntryLine.debit("110101", "Caja", new BigDecimal("500000")),
                AccountingEntryLine.credit("110201", "Banco", new BigDecimal("500000"))));

        IncomeStatementReportDTO r = run(entries);
        assertThat(r.nonOperatingIncome()).isEqualByComparingTo("0");
        assertThat(r.unclassifiedIncome()).isEqualByComparingTo("0");
        assertThat(r.netIncome()).isEqualByComparingTo("8871510");
        assertThat(r.netIncomeMargin()).isEqualByComparingTo("99.35");
        assertThat(r.netIncomeMargin()).isLessThan(new BigDecimal("100"));
        assertThat(r.warnings()).noneMatch(w -> w.contains("no operacionales"));

        // Un ingreso de caja sin clasificar (4299) no es ingreso operacional: va aparte.
        entries.add(entry("Ingreso de caja", EntryType.NORMAL,
                AccountingEntryLine.debit("110101", "Caja", new BigDecimal("30000")),
                AccountingEntryLine.credit("4299", "Ingresos por Clasificar", new BigDecimal("30000"))));
        IncomeStatementReportDTO conIngreso = run(entries);
        assertThat(conIngreso.totalRevenue()).isEqualByComparingTo("8930000");
        assertThat(conIngreso.nonOperatingIncome()).isEqualByComparingTo("0");
        assertThat(conIngreso.unclassifiedIncome()).isEqualByComparingTo("30000");
        assertThat(conIngreso.netIncome()).isEqualByComparingTo("8901510");
        assertThat(conIngreso.revenueBreakdown()).extracting(IncomeStatementReportDTO.CategoryBreakdown::accountName)
                .containsExactly("Ventas Nacionales");
        assertThat(conIngreso.warnings()).anyMatch(w -> w.contains("$30.000 en Ingresos por clasificar (4299)"));
    }

    private List<AccountingEntry> datasetSinAporte() {
        List<AccountingEntry> entries = new ArrayList<>();
        long[][] ventas = { { 101, 1_000_000 }, { 102, 2_500_000 }, { 103, 350_000 }, { 104, 4_200_000 },
                { 105, 780_000 }, { 106, 100_000 } };
        for (long[] v : ventas) {
            BigDecimal neto = BigDecimal.valueOf(v[1]);
            BigDecimal iva = neto.multiply(new BigDecimal("0.19"));
            entries.add(entry("Venta " + v[0], EntryType.SALE,
                    AccountingEntryLine.debit("110501", "Clientes", neto.add(iva)),
                    AccountingEntryLine.credit("410101", "Ventas Nacionales", neto),
                    AccountingEntryLine.credit("210401", "IVA Débito Fiscal", iva)));
        }
        for (long neto : new long[] { 1_200_000, 600_000, 2_000_000 }) {
            BigDecimal n = BigDecimal.valueOf(neto);
            BigDecimal iva = n.multiply(new BigDecimal("0.19"));
            entries.add(entry("Compra", EntryType.PURCHASE,
                    AccountingEntryLine.debit("110399", "Existencias por Clasificar", n),
                    AccountingEntryLine.debit("110801", "IVA Crédito Fiscal", iva),
                    AccountingEntryLine.credit("210101", "Proveedores", n.add(iva))));
        }
        entries.add(entry("Útiles de oficina", EntryType.NORMAL,
                AccountingEntryLine.debit("5299", "Gastos por Clasificar", new BigDecimal("45990")),
                AccountingEntryLine.credit("110101", "Caja", new BigDecimal("45990"))));
        entries.add(entry("Movilización", EntryType.NORMAL,
                AccountingEntryLine.debit("5299", "Gastos por Clasificar", new BigDecimal("12500")),
                AccountingEntryLine.credit("110101", "Caja", new BigDecimal("12500"))));
        return entries;
    }

    private IncomeStatementReportDTO run(List<AccountingEntry> entries) throws Exception {
        when(entryRepo.findByCompanyIdAndEntryDateBetween(any(), any(), any())).thenReturn(entries);
        when(accountRepo.findAll(any())).thenReturn(List.of());
        when(ai.generateExecutiveSummary(any())).thenReturn("ok");
        ReportingService service = new ReportingService(entryRepo, accountRepo, ai);
        return ScopedValue.where(CompanyContext.COMPANY_ID, company)
                .call(() -> service.generateIncomeStatement(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)));
    }

    private AccountingEntry entry(String description, EntryType type, AccountingEntryLine... lines) {
        return new AccountingEntry(company, LocalDate.of(2026, 12, 3), description, null, "TEST", null, null, null,
                null, "POSTED", List.of(lines), type);
    }
}
