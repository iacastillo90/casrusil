package com.casrusil.siierpai.modules.compliance.domain.model;

import java.math.BigDecimal;
import java.time.YearMonth;

/** Régimen tributario de primera categoría (Ley sobre Impuesto a la Renta, art. 14). */
public enum TaxRegime {
    /** Pro Pyme General, art. 14 D N°3: contabilidad completa, depreciación instantánea, sin corrección monetaria. */
    PRO_PYME_GENERAL("Pro Pyme General (14 D N°3)"),
    /** Pro Pyme Transparente, art. 14 D N°8: los dueños tributan directamente. */
    PRO_PYME_TRANSPARENTE("Pro Pyme Transparente (14 D N°8)"),
    /** Régimen general semi integrado, art. 14 A: aplica corrección monetaria. */
    GENERAL_14A("Régimen general (14 A)");

    /** Ley 21.755 y Circular SII N°53 de 2025: PPM rebajado para ingresos de agosto 2025 a diciembre 2027. */
    private static final YearMonth REDUCED_PPM_FROM = YearMonth.of(2025, 8);
    private static final YearMonth REDUCED_PPM_TO = YearMonth.of(2027, 12);

    private final String label;

    TaxRegime(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    /** Solo el régimen general aplica corrección monetaria tributaria al cierre anual. */
    public boolean appliesMonetaryCorrection() {
        return this == GENERAL_14A;
    }

    /**
     * Tasa legal de PPM (en %) para el mes, suponiendo año de inicio o ingresos brutos del año anterior
     * de hasta 50.000 UF. Sobre ese tope la tasa sube (0,25 % o 0,5 % en Pro Pyme), y en el régimen
     * general depende del impuesto del año anterior: en esos casos el contador fija la tasa de la empresa.
     * <ul>
     * <li>Pro Pyme General: 0,125 % entre agosto 2025 y diciembre 2027 (Circular SII 53/2025); 0,25 % fuera de ese rango.</li>
     * <li>Pro Pyme Transparente: 0,2 % (no tiene la rebaja de la Ley 21.755).</li>
     * <li>Régimen general 14 A: 1 % el primer año (art. 84 a) LIR).</li>
     * </ul>
     */
    public BigDecimal legalPpmRate(YearMonth period) {
        return switch (this) {
            case PRO_PYME_GENERAL -> isReducedPpmPeriod(period) ? new BigDecimal("0.125") : new BigDecimal("0.25");
            case PRO_PYME_TRANSPARENTE -> new BigDecimal("0.2");
            case GENERAL_14A -> BigDecimal.ONE;
        };
    }

    static boolean isReducedPpmPeriod(YearMonth period) {
        return period != null && !period.isBefore(REDUCED_PPM_FROM) && !period.isAfter(REDUCED_PPM_TO);
    }
}
