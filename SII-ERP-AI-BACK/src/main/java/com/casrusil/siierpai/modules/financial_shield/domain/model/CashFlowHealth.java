package com.casrusil.siierpai.modules.financial_shield.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Diagnóstico de salud de caja + pasaporte verde. Alimenta el widget del panel.
 *
 * <p>B30 (auditoría v6): sale de la misma proyección que {@code GET /treasury/ai-forecast}
 * a 30 días (saldo real de Caja y Banco + documentos contabilizados abiertos en su
 * vencimiento), con la empresa de la sesión. Si no hay datos, {@code status} es
 * {@link HealthStatus#INSUFFICIENT_DATA}, {@code dataAvailable} es {@code false} y los
 * montos van en {@code null}: nunca un $0 inventado.</p>
 *
 * @param projectedBalance30Days saldo de Caja y Banco proyectado al día 30 (= {@code predictedLiquidity}
 *                               de la tesorería); {@code null} sin datos
 * @param runwayEnd              primer día en que el saldo proyectado queda negativo, o {@code null}
 * @param currentBalance         saldo de Caja y Banco hoy (libro mayor); {@code null} sin datos
 * @param minimumBalance30Days   saldo más bajo de los próximos 30 días; {@code null} sin datos
 * @param dataAvailable          {@code false} si no hay movimientos de caja o banco ni documentos abiertos
 * @param message                explicación en español (qué se proyectó o qué falta)
 * @param source                 de dónde salen los datos
 */
public record CashFlowHealth(
        HealthStatus status,
        BigDecimal projectedBalance30Days,
        LocalDate runwayEnd,
        List<RiskFactor> riskFactors,
        GreenScore greenScore,
        List<FinancialOffer> offers,
        BigDecimal currentBalance,
        BigDecimal minimumBalance30Days,
        boolean dataAvailable,
        String message,
        String source) {

    public enum HealthStatus {
        HEALTHY, WARNING, CRITICAL,
        /** Sin movimientos de caja o banco ni documentos abiertos: no hay con qué proyectar. */
        INSUFFICIENT_DATA
    }
}
