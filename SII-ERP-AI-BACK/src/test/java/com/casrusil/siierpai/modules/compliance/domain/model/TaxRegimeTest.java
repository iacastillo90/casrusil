package com.casrusil.siierpai.modules.compliance.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.YearMonth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TaxRegimeTest {

    private static void assertRate(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual), () -> "esperado " + expected + " y fue " + actual);
    }

    @Test
    void proPymeGeneralTieneLaRebajaDeLaCircular53SoloEntreAgosto2025YDiciembre2027() {
        assertRate("0.25", TaxRegime.PRO_PYME_GENERAL.legalPpmRate(YearMonth.of(2025, 7)));
        assertRate("0.125", TaxRegime.PRO_PYME_GENERAL.legalPpmRate(YearMonth.of(2025, 8)));
        assertRate("0.125", TaxRegime.PRO_PYME_GENERAL.legalPpmRate(YearMonth.of(2026, 12)));
        assertRate("0.125", TaxRegime.PRO_PYME_GENERAL.legalPpmRate(YearMonth.of(2027, 12)));
        assertRate("0.25", TaxRegime.PRO_PYME_GENERAL.legalPpmRate(YearMonth.of(2028, 1)));
    }

    @Test
    void transparenteYGeneralNoTienenLaRebaja() {
        assertRate("0.2", TaxRegime.PRO_PYME_TRANSPARENTE.legalPpmRate(YearMonth.of(2026, 5)));
        assertRate("1", TaxRegime.GENERAL_14A.legalPpmRate(YearMonth.of(2026, 5)));
    }

    @Test
    void soloElRegimenGeneralAplicaCorreccionMonetaria() {
        assertTrue(TaxRegime.GENERAL_14A.appliesMonetaryCorrection());
        assertFalse(TaxRegime.PRO_PYME_GENERAL.appliesMonetaryCorrection());
        assertFalse(TaxRegime.PRO_PYME_TRANSPARENTE.appliesMonetaryCorrection());
    }

    @Test
    void laTasaDelContadorReemplazaALaLegalYNullVuelveALaLegal() {
        CompanyTaxSettings legal = CompanyTaxSettings.defaults();
        assertTrue(legal.isLegalPpmRate());
        assertRate("0.125", legal.ppmRateFor(YearMonth.of(2026, 3)));

        CompanyTaxSettings fijada = new CompanyTaxSettings(TaxRegime.PRO_PYME_GENERAL, new BigDecimal("0.5"), true);
        assertFalse(fijada.isLegalPpmRate());
        assertRate("0.5", fijada.ppmRateFor(YearMonth.of(2026, 3)));
    }
}
