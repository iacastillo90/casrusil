package com.casrusil.siierpai.modules.ai_assistant.application.tools;

import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.model.BalanceSheetReport;
import com.casrusil.siierpai.modules.accounting.domain.model.F29Report;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.accounting.domain.service.BalanceSheetService;
import com.casrusil.siierpai.modules.accounting.domain.service.F29CalculatorService;
import com.casrusil.siierpai.modules.accounting.domain.service.PeriodClosingService;
import com.casrusil.siierpai.modules.ai_assistant.domain.model.Tool;
import com.casrusil.siierpai.modules.ai_assistant.domain.model.ToolArgumentException;
import com.casrusil.siierpai.modules.ai_assistant.domain.model.ToolArguments;
import com.casrusil.siierpai.modules.ai_assistant.support.AuditV4Dataset;
import com.casrusil.siierpai.modules.fees.application.service.FeeReceiptService;
import com.casrusil.siierpai.modules.fees.domain.model.FeeReceipt;
import com.casrusil.siierpai.modules.inventory.application.service.InventoryUseCase;
import com.casrusil.siierpai.modules.inventory.domain.dto.ProductResponse;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.SearchInvoicesUseCase;
import com.casrusil.siierpai.modules.payroll.application.service.PayrollUseCase;
import com.casrusil.siierpai.modules.payroll.domain.dto.EmployeeResponse;
import com.casrusil.siierpai.modules.treasury.application.service.CashManagementService;
import com.casrusil.siierpai.modules.treasury.domain.model.CashTransaction;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Aislamiento por empresa de CADA herramienta del asistente, con dos empresas.
 *
 * <p>Cada servicio simulado responde según la empresa que recibe: A tiene sus datos y B
 * tiene un dato marcado "SECRETO DE B" (y el monto 9.999.000). Ejecutando en el contexto
 * de A la salida nunca contiene el secreto; en el contexto de B sí (prueba que la
 * simulación está conectada). Además, ninguna herramienta acepta la empresa por
 * parámetro: un {@code companyId} en los argumentos se rechaza antes de ejecutar.
 */
class AssistantToolsTenantIsolationTest {

    private static final String SECRET = "SECRETO DE B";
    private static final String SECRET_AMOUNT = "9999000";
    private static final YearMonth DIC = YearMonth.of(2026, 12);

    private static final CompanyId A = CompanyId.random();
    private static final CompanyId B = CompanyId.random();

    private static CashManagementService cashService;

    static Stream<Arguments> tools() {
        // --- facturas
        SearchInvoicesUseCase invoices = mock(SearchInvoicesUseCase.class);
        when(invoices.getInvoicesByCompany(A)).thenReturn(AuditV4Dataset.invoicesA(A));
        when(invoices.getInvoicesByCompany(B)).thenReturn(AuditV4Dataset.invoicesB(B));

        // --- F29
        F29CalculatorService f29 = mock(F29CalculatorService.class);
        when(f29.calculateF29(eq(A), any())).thenReturn(f29Report(1_677_700, "IVA débito"));
        when(f29.calculateF29(eq(B), any())).thenReturn(f29Report(9_999_000, SECRET));

        // --- balance
        BalanceSheetService balance = mock(BalanceSheetService.class);
        when(balance.generateBalanceSheet(eq(A), any())).thenReturn(new BalanceSheetReport(LocalDate.of(2026, 12, 31),
                bd(441_510), bd(0), bd(441_510), Map.of("Caja", bd(441_510)), Map.of(), Map.of(), true));
        when(balance.generateBalanceSheet(eq(B), any())).thenReturn(new BalanceSheetReport(LocalDate.of(2026, 12, 31),
                bd(9_999_000), bd(0), bd(9_999_000), Map.of(SECRET, bd(9_999_000)), Map.of(), Map.of(), true));

        // --- libro diario
        AccountingEntryRepository entries = mock(AccountingEntryRepository.class);
        AccountingEntry entryA = entry("Venta folio 101", 1_190_000);
        AccountingEntry entryB = entry(SECRET, 9_999_000);
        when(entries.findByCompanyIdAndEntryDateBetween(eq(A), any(), any())).thenReturn(List.of(entryA));
        when(entries.findByCompanyIdAndEntryDateBetween(eq(B), any(), any())).thenReturn(List.of(entryB));

        // --- estado del período
        PeriodClosingService periods = mock(PeriodClosingService.class);
        when(periods.isPeriodClosed(eq(A), any())).thenReturn(false);
        when(periods.isPeriodClosed(eq(B), any())).thenReturn(true);

        // --- caja
        cashService = mock(CashManagementService.class);
        when(cashService.listCashTransactions(A)).thenReturn(List.of(cash(A, "Aporte de caja chica", 500_000)));
        when(cashService.listCashTransactions(B)).thenReturn(List.of(cash(B, SECRET, 9_999_000)));

        // --- inventario (el puerto recibe el id como texto)
        InventoryUseCase inventory = mock(InventoryUseCase.class);
        when(inventory.getAllProducts(A.value().toString())).thenReturn(List.of(product("Resma carta", 75, 3000)));
        when(inventory.getAllProducts(B.value().toString())).thenReturn(List.of(product(SECRET, 1, 9_999_000)));

        // --- honorarios
        FeeReceiptService fees = mock(FeeReceiptService.class);
        FeeReceipt feeA = fee("Honorario A", 152_500, 15_250);
        FeeReceipt feeB = fee(SECRET, 9_999_000, 1_000);
        when(fees.listFees(eq(A), any())).thenReturn(List.of(feeA));
        when(fees.listFees(eq(B), any())).thenReturn(List.of(feeB));

        // --- empleados
        PayrollUseCase payroll = mock(PayrollUseCase.class);
        when(payroll.getEmployees(A.value().toString())).thenReturn(
                List.of(new EmployeeResponse(1L, "Pedro Rojas", "15111111-1", bd(600_000), "CAPITAL", "FONASA")));
        when(payroll.getEmployees(B.value().toString())).thenReturn(
                List.of(new EmployeeResponse(2L, SECRET, "1-9", bd(9_999_000), "CAPITAL", "FONASA")));

        return Stream.of(
                Arguments.of(new SearchInvoicesTool(invoices), "{}"),
                Arguments.of(new SearchInvoicesTool(invoices), "{\"folio\":101}"),
                Arguments.of(new GetInvoiceTotalsTool(invoices), "{\"period\":\"2026-12\",\"transaction_type\":\"SALE\"}"),
                Arguments.of(new CalculateF29Tool(f29), "{\"period\":\"2026-12\"}"),
                Arguments.of(new GetBalanceSheetTool(balance), "{\"date\":\"2026-12-31\"}"),
                Arguments.of(new GetJournalSummaryTool(entries), "{\"period\":\"2026-12\"}"),
                Arguments.of(new GetPeriodStatusTool(periods), "{\"period\":\"2026-12\"}"),
                Arguments.of(new GetCashMovementsTool(cashService), "{}"),
                Arguments.of(new GetInventoryStatusTool(inventory), "{}"),
                Arguments.of(new GetFeesSummaryTool(fees), "{\"period\":\"2026-12\"}"),
                Arguments.of(new GetEmployeesSummaryTool(payroll), "{}"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("tools")
    void empresaA_nuncaVeDatosDeB(Tool tool, String json) throws Exception {
        ToolArguments args = ToolArguments.parse(json, tool.parameters());

        String outA = ScopedValue.where(CompanyContext.COMPANY_ID, A).call(() -> tool.execute(args));
        String outB = ScopedValue.where(CompanyContext.COMPANY_ID, B).call(() -> tool.execute(args));

        if (tool instanceof GetPeriodStatusTool) {
            assertTrue(outA.contains("ABIERTO"), outA);
            assertTrue(outB.contains("CERRADO"), outB);
            return;
        }
        assertFalse(outA.contains(SECRET), tool.name() + " filtró datos de B: " + outA);
        assertFalse(outA.contains(SECRET_AMOUNT), tool.name() + " filtró un monto de B: " + outA);
        assertTrue(outB.contains(SECRET) || outB.contains(SECRET_AMOUNT),
                tool.name() + ": la simulación de B no está conectada: " + outB);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("tools")
    void ningunaHerramientaAceptaLaEmpresaPorParametro(Tool tool, String ignored) {
        for (String key : List.of("companyId", "company_id", "tenant", "empresa")) {
            assertThrows(ToolArgumentException.class,
                    () -> ToolArguments.parse("{\"" + key + "\":\"" + B.value() + "\"}", tool.parameters()),
                    tool.name() + " aceptó " + key);
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("tools")
    void sinContextoDeEmpresaNoEjecuta(Tool tool, String json) {
        ToolArguments args = ToolArguments.parse(json, tool.parameters());
        assertThrows(RuntimeException.class, () -> tool.execute(args));
    }

    @Test
    void registrarCaja_escribeEnLaEmpresaDeLaSesion() throws Exception {
        CashManagementService cash = mock(CashManagementService.class);
        RegisterCashMovementTool tool = new RegisterCashMovementTool(cash);
        assertTrue(tool.writes());
        ToolArguments args = ToolArguments.parse(
                "{\"date\":\"2026-12-06\",\"description\":\"Café\",\"amount\":-10000}", tool.parameters());

        ScopedValue.where(CompanyContext.COMPANY_ID, A).call(() -> tool.execute(args));

        ArgumentCaptor<CashTransaction> captor = ArgumentCaptor.forClass(CashTransaction.class);
        verify(cash).recordCashTransaction(captor.capture());
        assertEquals(A, captor.getValue().getCompanyId());
        assertEquals(0, bd(-10_000).compareTo(captor.getValue().getAmount()));
        assertThrows(ToolArgumentException.class, () -> ToolArguments.parse(
                "{\"date\":\"2026-12-06\",\"description\":\"x\",\"amount\":1,\"companyId\":\"" + B.value() + "\"}",
                tool.parameters()));
    }

    // ------------------------------------------------------------------ helpers

    private static F29Report f29Report(long vatDebit, String lineDescription) {
        return new F29Report(DIC, bd(vatDebit), bd(0), bd(0), bd(0), bd(vatDebit), bd(0), null, null, null, null,
                List.of(new F29Report.F29Line("538", lineDescription, bd(vatDebit))), List.of());
    }

    private static AccountingEntry entry(String description, long amount) {
        AccountingEntry e = mock(AccountingEntry.class);
        when(e.getEntryDate()).thenReturn(LocalDate.of(2026, 12, 1));
        when(e.getDescription()).thenReturn(description);
        when(e.getTotalDebit()).thenReturn(bd(amount));
        when(e.getLines()).thenReturn(List.of(new AccountingEntryLine("1101", "Caja", bd(amount), bd(0)),
                new AccountingEntryLine("4101", "Ventas", bd(0), bd(amount))));
        return e;
    }

    private static CashTransaction cash(CompanyId c, String description, long amount) {
        return CashTransaction.create(c, LocalDate.of(2026, 12, 2), description, bd(amount), null, null, "CLP",
                BigDecimal.ONE);
    }

    private static ProductResponse product(String name, long stock, long cost) {
        return ProductResponse.builder().sku("SKU").name(name).currentStock(bd(stock)).averageCost(bd(cost))
                .minStock(bd(1)).build();
    }

    private static FeeReceipt fee(String issuer, long gross, long retention) {
        FeeReceipt f = mock(FeeReceipt.class);
        when(f.getIssuerName()).thenReturn(issuer);
        when(f.getIssueDate()).thenReturn(LocalDate.of(2026, 12, 3));
        when(f.getGrossAmount()).thenReturn(bd(gross));
        when(f.getRetentionAmount()).thenReturn(bd(retention));
        when(f.getNetAmount()).thenReturn(bd(gross - retention));
        when(f.getFolio()).thenReturn(1L);
        return f;
    }

    private static BigDecimal bd(long v) {
        return BigDecimal.valueOf(v);
    }
}
