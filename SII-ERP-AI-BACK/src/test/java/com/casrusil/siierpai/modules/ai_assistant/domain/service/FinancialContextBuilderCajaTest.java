package com.casrusil.siierpai.modules.ai_assistant.domain.service;

import com.casrusil.siierpai.modules.accounting.application.service.CashFlowProjectionService;
import com.casrusil.siierpai.modules.accounting.application.service.CashFlowProjectionService.CashFlowProjection;
import com.casrusil.siierpai.modules.accounting.application.service.CashFlowProjectionService.MonthlyProjection;
import com.casrusil.siierpai.modules.accounting.application.service.DuplicateInvoiceDetector;
import com.casrusil.siierpai.modules.accounting.application.service.SuspiciousAmountDetector;
import com.casrusil.siierpai.modules.accounting.domain.model.DraftF29;
import com.casrusil.siierpai.modules.accounting.domain.model.F29Report;
import com.casrusil.siierpai.modules.accounting.domain.service.F29CalculatorService;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.SearchInvoicesUseCase;
import com.casrusil.siierpai.modules.sustainability.infrastructure.persistence.repository.SustainabilityRecordRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * H6: el contexto de la IA usa la proyección de /treasury y, sin datos, dice "sin datos
 * suficientes" en vez de "liquidez saludable" con promedios en $0.
 */
class FinancialContextBuilderCajaTest {

    private static CashFlowProjection sinDatos(int unposted, long receivables) {
        return new CashFlowProjection(List.of(), null, null, false, "No hay datos para proyectar", 90, null, null,
                null, null, BigDecimal.valueOf(receivables), BigDecimal.ZERO, unposted, List.of(), null, null);
    }

    private static CashFlowProjection auditoriaV6() {
        return new CashFlowProjection(List.of(
                new MonthlyProjection(YearMonth.of(2026, 12), new BigDecimal("1190000"), new BigDecimal("1428000"),
                        new BigDecimal("-238000"), new BigDecimal("-238000")),
                new MonthlyProjection(YearMonth.of(2027, 1), new BigDecimal("9317700"), new BigDecimal("3094000"),
                        new BigDecimal("6223700"), new BigDecimal("5985700"))),
                new BigDecimal("3502567"), new BigDecimal("1507333"), true, "Proyección a 90 días", 90,
                BigDecimal.ZERO, new BigDecimal("5985700"), BigDecimal.ZERO, BigDecimal.ZERO,
                new BigDecimal("714000"), BigDecimal.ZERO, 2, List.of(), new BigDecimal("-238000"),
                LocalDate.parse("2026-12-31"));
    }

    @Test
    void sinDatosDiceSinDatosSuficientesYNoEscribeMontos() {
        String section = FinancialContextBuilder.cashFlowSection(sinDatos(0, 0));

        assertThat(section).contains("Sin datos suficientes para proyectar la caja");
        assertThat(section).doesNotContain("$").doesNotContain("SALUDABLE").doesNotContain("Promedio");
        assertThat(AmountVerifier.extractAmounts(section)).isEmpty();
    }

    @Test
    void sinDatosPeroConDocumentosSinContabilizarLosInformaAparte() {
        String section = FinancialContextBuilder.cashFlowSection(sinDatos(2, 714_000));

        assertThat(section).contains("Sin datos suficientes")
                .contains("Sin contabilizar (NO incluidos en la proyección): 2 documentos, por cobrar $714.000");
    }

    @Test
    void conDatosUsaLosMontosDeTesoreria() {
        String section = FinancialContextBuilder.cashFlowSection(auditoriaV6());

        assertThat(section).contains("ALERTA DE LIQUIDEZ (misma proyección de Tesorería, 90 días)")
                .contains("queda negativo el 2026-12-31 (mínimo -$238.000)")
                .contains("Saldo actual de Caja y Banco: $0")
                .contains("Saldo proyectado al final del horizonte: $5.985.700")
                .contains("Promedio mensual (3 meses): Cobros $3.502.567 | Pagos $1.507.333")
                .contains("2027-01: cobros $9.317.700, pagos $3.094.000, saldo al cierre $5.985.700")
                .contains("Sin contabilizar (NO incluidos en la proyección): 2 documentos, por cobrar $714.000");
    }

    @Test
    void elContextoCompletoSinDatosNoInventaLiquidezNiHuella() {
        CompanyId company = CompanyId.random();
        F29CalculatorService f29 = mock(F29CalculatorService.class);
        F29Report report = new F29Report(YearMonth.now(), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, List.of(), List.of());
        when(f29.calculateDraftF29(any(), any())).thenReturn(new DraftF29(report, List.of(), true));
        SearchInvoicesUseCase search = mock(SearchInvoicesUseCase.class);
        when(search.getInvoicesByCompany(company)).thenReturn(List.of());
        CashFlowProjectionService cash = mock(CashFlowProjectionService.class);
        when(cash.projectCashFlow(any(), anyInt())).thenReturn(sinDatos(0, 0));
        DuplicateInvoiceDetector dup = mock(DuplicateInvoiceDetector.class);
        when(dup.detectDuplicates(company)).thenReturn(List.of());
        SuspiciousAmountDetector sus = mock(SuspiciousAmountDetector.class);
        when(sus.detectSuspiciousAmounts(company)).thenReturn(List.of());
        SustainabilityRecordRepository green = mock(SustainabilityRecordRepository.class);

        String context = new FinancialContextBuilder(f29, search, cash, dup, sus, green).buildDailyContext(company);

        assertThat(context).contains("Sin datos suficientes para proyectar la caja")
                .contains("Sin datos suficientes: no hay registros de huella de carbono")
                .doesNotContain("LIQUIDEZ SALUDABLE")
                .doesNotContain("Bajo Impacto");
    }
}
