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
        /**
         * Margen neto % = utilidad neta / ingresos totales (operacionales + no operacionales).
         * Sobre ingresos totales para que un ingreso no operacional no lleve el margen
         * sobre 100% (auditoría v5: "margen neto 104,9%").
         */
        BigDecimal netIncomeMargin,
        /** Ingresos operacionales (41) por cuenta; no incluye los no operacionales. */
        List<CategoryBreakdown> revenueBreakdown,
        /** Costo de ventas (51) y gastos de operación por cuenta. */
        List<CategoryBreakdown> expenseBreakdown,
        String aiAnalysis, // Resumen de IA (opcional)
        /** Resultado operacional = utilidad bruta − gastos de operación. */
        BigDecimal operatingIncome,
        /** Ingresos no operacionales (cuentas 42, p. ej. aporte de caja); no entran en totalRevenue. */
        BigDecimal nonOperatingIncome,
        /** Margen bruto % = utilidad bruta / ingresos operacionales. */
        BigDecimal grossMargin,
        /** Advertencias para mostrar junto al estado (p. ej. costo de ventas sin registrar). */
        List<String> warnings,
        /** Margen operacional % = resultado operacional / ingresos operacionales. */
        BigDecimal operatingMargin,
        /** Ingresos no operacionales (42) por cuenta. */
        List<CategoryBreakdown> nonOperatingBreakdown
) {
    public record PeriodDTO(java.time.LocalDate from, java.time.LocalDate to) {
    }

    public record CategoryBreakdown(String accountName, BigDecimal amount, double percentage) {
    }
}
