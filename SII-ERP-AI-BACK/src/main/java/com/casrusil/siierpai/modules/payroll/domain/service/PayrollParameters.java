package com.casrusil.siierpai.modules.payroll.domain.service;

import java.math.BigDecimal;
import java.util.Map;

/**
 * Parámetros legales de un período de remuneraciones (Chile).
 *
 * @param pensionCapUf          tope imponible mensual AFP y salud, en UF
 * @param unemploymentCapUf     tope imponible mensual del Seguro de Cesantía, en UF
 * @param afpRates              cotización del trabajador por AFP (10% + comisión), como fracción
 * @param defaultAfpRate        tasa a usar si la AFP del trabajador no está en la tabla
 * @param sisRate               Seguro de Invalidez y Sobrevivencia, cargo empleador
 * @param employerPensionRate   cotización adicional del empleador por la reforma de pensiones
 *                              (Ley 21.735), sin contar el SIS
 * @param mutualRate            cotización Ley 16.744 (básica + adicional + Ley Sanna)
 * @param healthRate            cotización legal de salud (7%)
 * @param gratificationRate     gratificación del art. 50 del Código del Trabajo (25%)
 * @param gratificationCapImm   tope anual de la gratificación del art. 50, en ingresos mínimos (4,75)
 */
public record PayrollParameters(
        BigDecimal pensionCapUf,
        BigDecimal unemploymentCapUf,
        Map<String, BigDecimal> afpRates,
        BigDecimal defaultAfpRate,
        BigDecimal sisRate,
        BigDecimal employerPensionRate,
        BigDecimal mutualRate,
        BigDecimal healthRate,
        BigDecimal gratificationRate,
        BigDecimal gratificationCapImm) {

    /** Cotización del trabajador para la AFP indicada (sin distinguir mayúsculas ni espacios). */
    public BigDecimal afpRate(String afp) {
        if (afp == null) {
            return defaultAfpRate;
        }
        return afpRates.getOrDefault(normalizeAfp(afp), defaultAfpRate);
    }

    public boolean knowsAfp(String afp) {
        return afp != null && afpRates.containsKey(normalizeAfp(afp));
    }

    public static String normalizeAfp(String afp) {
        return afp.trim().toUpperCase().replaceAll("[^A-Z]", "");
    }
}
