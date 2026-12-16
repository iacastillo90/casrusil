package com.casrusil.siierpai.modules.compliance.domain.model;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.ZoneId;

/**
 * Configuración tributaria de una empresa.
 *
 * @param regime     régimen de primera categoría
 * @param ppmRate    tasa de PPM fijada por el contador, en % (0.125 = 0,125 % de los ingresos brutos del mes);
 *                   null para usar la tasa legal del régimen según el período
 * @param configured false si la empresa aún no la ha guardado y se usan los valores por defecto
 */
public record CompanyTaxSettings(TaxRegime regime, BigDecimal ppmRate, boolean configured) {

    public static final TaxRegime DEFAULT_REGIME = TaxRegime.PRO_PYME_GENERAL;
    private static final ZoneId CHILE = ZoneId.of("America/Santiago");

    /** Pro Pyme General con la tasa legal de PPM de cada mes. */
    public static CompanyTaxSettings defaults() {
        return new CompanyTaxSettings(DEFAULT_REGIME, null, false);
    }

    /** Tasa de PPM que se aplica en el período: la del contador si la fijó, si no la legal del régimen. */
    public BigDecimal ppmRateFor(YearMonth period) {
        return ppmRate != null ? ppmRate : regime.legalPpmRate(period);
    }

    /** Tasa que rige el mes en curso, para mostrarla en pantalla. */
    public BigDecimal getCurrentPpmRate() {
        return ppmRateFor(YearMonth.now(CHILE));
    }

    /** true si la tasa sale de la ley y no de una fijada por el contador. */
    public boolean isLegalPpmRate() {
        return ppmRate == null;
    }

    public String getRegimeLabel() {
        return regime.getLabel();
    }

    public boolean isMonetaryCorrectionApplicable() {
        return regime.appliesMonetaryCorrection();
    }
}
