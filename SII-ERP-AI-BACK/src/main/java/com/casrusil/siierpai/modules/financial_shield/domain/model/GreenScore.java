package com.casrusil.siierpai.modules.financial_shield.domain.model;

import java.math.BigDecimal;
import java.util.List;

/**
 * Representa el "Pasaporte Verde" de la empresa.
 *
 * <p>D11: mientras no haya metodología oficial, {@code level} es {@code SIN_DATOS} o
 * {@code SIN_PARAMETROS}, el puntaje es 0 y no hay beneficios. La huella medida sí
 * es un dato real de la empresa y se informa.</p>
 */
public record GreenScore(
        int score, // 0-100
        String level, // SIN_DATOS, SIN_PARAMETROS
        List<String> benefits, // Beneficios activos (vacío sin metodología)
        BigDecimal carbonFootprintKg // Huella de los últimos 6 meses; null sin registros
) {
    public boolean isEligibleForGreenCredit() {
        return score >= 70;
    }
}
