package com.casrusil.siierpai.modules.annual_close.application.service;

import com.casrusil.siierpai.modules.compliance.domain.model.TaxRegime;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Impuesto de Primera Categoría (IDPC) sobre la renta líquida imponible.
 * <ul>
 * <li>Régimen general 14 A: 27 %.</li>
 * <li>Pro Pyme General 14 D N°3: 12,5 % en los años comerciales 2025, 2026 y 2027 y 15 % en 2028
 * (Ley 21.755, Circular SII 53/2025; la rebaja exige la cotización del empleador de cada año);
 * 25 % fuera de ese tramo.</li>
 * <li>Pro Pyme Transparente 14 D N°8: 0 %, los dueños tributan en sus impuestos personales.</li>
 * </ul>
 */
@Service
public class IDPCCalculatorService {

    public BigDecimal rateFor(TaxRegime regime, int fiscalYear) {
        return switch (regime) {
            case GENERAL_14A -> new BigDecimal("0.27");
            case PRO_PYME_TRANSPARENTE -> BigDecimal.ZERO;
            case PRO_PYME_GENERAL -> {
                if (fiscalYear >= 2025 && fiscalYear <= 2027) {
                    yield new BigDecimal("0.125");
                }
                yield fiscalYear == 2028 ? new BigDecimal("0.15") : new BigDecimal("0.25");
            }
        };
    }

    public BigDecimal calculateIDPC(BigDecimal rli, TaxRegime regime, int fiscalYear) {
        if (rli == null || rli.signum() <= 0) {
            return BigDecimal.ZERO; // Sin impuesto sobre pérdidas.
        }
        return rli.multiply(rateFor(regime, fiscalYear)).setScale(0, RoundingMode.HALF_UP);
    }
}
