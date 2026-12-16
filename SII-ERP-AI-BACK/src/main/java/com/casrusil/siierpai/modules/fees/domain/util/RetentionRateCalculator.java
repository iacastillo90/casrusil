package com.casrusil.siierpai.modules.fees.domain.util;

import java.math.BigDecimal;
import java.time.Year;

/**
 * Tasa de retención de boletas de honorarios (art. 74 N°2 LIR) según el calendario
 * de la Ley 21.133: sube 0,75 puntos al año desde 2020 y llega a 17% en 2028.
 * Fuente: sii.cl, "Boletas de honorarios" (14,5% en 2025, 15,25% en 2026, 16% en 2027, 17% en 2028).
 */
public final class RetentionRateCalculator {

    private RetentionRateCalculator() {
    }

    /** Tasa como fracción (0,1525 = 15,25%). */
    public static BigDecimal getRate(Year year) {
        int y = year.getValue();
        if (y <= 2019) return new BigDecimal("0.1000");
        return switch (y) {
            case 2020 -> new BigDecimal("0.1075");
            case 2021 -> new BigDecimal("0.1150");
            case 2022 -> new BigDecimal("0.1225");
            case 2023 -> new BigDecimal("0.1300");
            case 2024 -> new BigDecimal("0.1375");
            case 2025 -> new BigDecimal("0.1450");
            case 2026 -> new BigDecimal("0.1525");
            case 2027 -> new BigDecimal("0.1600");
            default -> new BigDecimal("0.1700"); // 2028 en adelante
        };
    }

    /** Tasa en porcentaje (15.25). */
    public static BigDecimal getPercent(Year year) {
        return getRate(year).movePointRight(2).stripTrailingZeros();
    }
}
