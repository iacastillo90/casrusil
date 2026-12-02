package com.casrusil.siierpai.modules.annual_close.application.service;

import com.casrusil.siierpai.modules.annual_close.domain.model.TaxRegime;
import com.casrusil.siierpai.shared.domain.exception.UnprocessableEntityException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

/**
 * Impuesto de Primera Categoría por régimen y año comercial.
 *
 * <p>Fuente: SII, "¿Qué tasas de Impuesto de Primera Categoría se aplican desde el
 * año 1977 en adelante?"
 * (https://www.sii.cl/preguntas_frecuentes/declaracion_renta/001_140_4708.htm),
 * consultada el 2026-12-01:</p>
 * <ul>
 * <li>Art. 14 A: año comercial 2020 y siguientes → 27%.</li>
 * <li>Art. 14 D N°3 (Pro Pyme General): años comerciales 2020–2023 → 10%;
 * 2024–2027 → 12,5%; 2028 → 15% (la tabla del SII no indica el año tributario
 * de esa fila ❔).</li>
 * <li>Art. 14 D N°8 (Pro Pyme Transparente): liberada de IDPC; tributan los
 * propietarios (SII, Regímenes Operación Renta 2025).</li>
 * </ul>
 * Un año o régimen sin tasa documentada responde 422 en vez de suponer una.
 * (Pendiente decisión del dueño F04: mover la tabla a {@code tax_parameters}.)
 */
@Service
public class IDPCCalculatorService {

    private static final BigDecimal RATE_27 = new BigDecimal("0.27");
    private static final BigDecimal RATE_10 = new BigDecimal("0.10");
    private static final BigDecimal RATE_12_5 = new BigDecimal("0.125");
    private static final BigDecimal RATE_15 = new BigDecimal("0.15");

    /** Tasa del IDPC (fracción) para el régimen y el año comercial. */
    public BigDecimal rateFor(TaxRegime regime, int fiscalYear) {
        if (regime == null) {
            throw new UnprocessableEntityException("El perfil tributario no tiene régimen");
        }
        return switch (regime) {
            case REGIME_14A_SEMI_INTEGRADO -> {
                if (fiscalYear >= 2020) {
                    yield RATE_27;
                }
                throw undocumented(regime, fiscalYear);
            }
            case REGIME_14D3_PROPYME_GENERAL -> {
                if (fiscalYear >= 2020 && fiscalYear <= 2023) {
                    yield RATE_10;
                }
                if (fiscalYear >= 2024 && fiscalYear <= 2027) {
                    yield RATE_12_5;
                }
                if (fiscalYear == 2028) {
                    yield RATE_15;
                }
                throw undocumented(regime, fiscalYear);
            }
            case REGIME_14D8_PROPYME_TRANSPARENTE -> BigDecimal.ZERO;
            case REGIME_RENTA_PRESUNTA -> throw new UnprocessableEntityException(
                    "El cálculo del F22 para renta presunta no está implementado (sus reglas no están en esta versión)");
        };
    }

    public BigDecimal calculateIDPC(BigDecimal rli, TaxRegime regime, int fiscalYear) {
        BigDecimal rate = rateFor(regime, fiscalYear);
        if (rli == null || rli.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO; // sin impuesto sobre pérdida
        }
        return rli.multiply(rate).setScale(0, java.math.RoundingMode.HALF_UP);
    }

    /**
     * @deprecated sin año no se puede elegir la tasa correcta; usar
     *             {@link #calculateIDPC(BigDecimal, TaxRegime, int)}. Asume el año
     *             comercial en curso.
     */
    @Deprecated
    public BigDecimal calculateIDPC(BigDecimal rli, TaxRegime regime) {
        return calculateIDPC(rli, regime, java.time.Year.now().getValue());
    }

    private static UnprocessableEntityException undocumented(TaxRegime regime, int fiscalYear) {
        return new UnprocessableEntityException("No hay tasa de IDPC documentada para " + regime
                + " en el año comercial " + fiscalYear + ": no se calcula con una tasa supuesta");
    }
}
