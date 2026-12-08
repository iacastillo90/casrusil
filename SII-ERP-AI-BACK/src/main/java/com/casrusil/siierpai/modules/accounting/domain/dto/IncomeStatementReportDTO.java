package com.casrusil.siierpai.modules.accounting.domain.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * DTO Inteligente para el Estado de Resultados.
 * Incluye análisis narrativo generado por IA.
 */
public record IncomeStatementReportDTO(
        PeriodDTO period,
        /** Ingresos operacionales (cuentas 41). */
        BigDecimal totalRevenue,
        BigDecimal totalCostOfSales,
        BigDecimal grossProfit,
        BigDecimal totalOperatingExpenses,
        BigDecimal netIncome,
        BigDecimal netIncomeMargin, // %
        List<CategoryBreakdown> revenueBreakdown, // Detalle por cuenta
        List<CategoryBreakdown> expenseBreakdown, // Detalle por cuenta
        String aiAnalysis, // Resumen de IA (opcional)
        /** Resultado operacional = utilidad bruta − gastos de operación. */
        BigDecimal operatingIncome,
        /** Ingresos no operacionales (cuentas 42, p. ej. aporte de caja); no entran en totalRevenue. */
        BigDecimal nonOperatingIncome,
        /** Margen bruto % = utilidad bruta / ingresos operacionales. */
        BigDecimal grossMargin,
        /** Advertencias para mostrar junto al estado (p. ej. costo de ventas sin registrar). */
        List<String> warnings
) {
    public record PeriodDTO(java.time.LocalDate from, java.time.LocalDate to) {
    }

    public record CategoryBreakdown(String accountName, BigDecimal amount, double percentage) {
    }
}
