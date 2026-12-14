package com.casrusil.siierpai.modules.treasury.domain.port.in;

import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import java.math.BigDecimal;
import java.util.List;

/**
 * Proyección de tesorería (ronda P4, B17): sale del saldo real de Caja y Banco
 * y de los documentos abiertos con su vencimiento. Si no hay datos, lo dice
 * ({@code dataAvailable = false}) en vez de mostrar montos de ejemplo.
 */
public interface TreasuryAiPredictorUseCase {
    AiForecastReport predictCashFlow(CompanyId companyId, int daysToPredict);

    /**
     * @param currentLiquidity      saldo actual de Caja + Banco según el libro mayor
     * @param predictedLiquidity    saldo al final del horizonte
     * @param trend                 POSITIVE si el saldo final es mayor o igual al actual
     * @param riskAlerts            alertas (saldo negativo, documentos vencidos)
     * @param dailyForecast         saldo proyectado por día
     * @param dataAvailable         {@code false} si no hay ni saldos ni documentos: no hay proyección
     * @param simulated             siempre {@code false} (la versión anterior era simulada)
     * @param message               explicación para el usuario
     * @param source                de dónde salen los datos
     * @param expectedInflows       cobros esperados dentro del horizonte (incluye vencidos)
     * @param expectedOutflows      pagos esperados dentro del horizonte (incluye vencidos)
     * @param overdueReceivables    facturas por cobrar ya vencidas (se proyectan en el día 1)
     * @param overduePayables       facturas por pagar ya vencidas (se proyectan en el día 1)
     * @param documentsBeyondHorizon documentos abiertos que vencen después del horizonte
     */
    record AiForecastReport(
        BigDecimal currentLiquidity,
        BigDecimal predictedLiquidity,
        String trend,
        List<String> riskAlerts,
        List<ForecastPoint> dailyForecast,
        boolean dataAvailable,
        boolean simulated,
        String message,
        String source,
        BigDecimal expectedInflows,
        BigDecimal expectedOutflows,
        BigDecimal overdueReceivables,
        BigDecimal overduePayables,
        int documentsBeyondHorizon,
        /** B34: saldo de ventas abiertas sin asiento (no se suma a la proyección). */
        BigDecimal unpostedReceivables,
        /** B34: saldo de compras abiertas sin asiento (no se suma a la proyección). */
        BigDecimal unpostedPayables,
        /** B34: cantidad de documentos abiertos sin asiento. */
        int unpostedDocuments
    ) {}

    /**
     * @param inflows  cobros que vencen ese día
     * @param outflows pagos que vencen ese día
     */
    record ForecastPoint(
        String date,
        BigDecimal estimatedAmount,
        BigDecimal inflows,
        BigDecimal outflows
    ) {}
}
