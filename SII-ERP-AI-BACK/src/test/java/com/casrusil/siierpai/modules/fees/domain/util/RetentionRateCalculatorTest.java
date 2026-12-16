package com.casrusil.siierpai.modules.fees.domain.util;

import org.junit.jupiter.api.Test;

import java.time.Year;

import static org.assertj.core.api.Assertions.assertThat;

/** Calendario de retención de boletas de honorarios de la Ley 21.133. */
class RetentionRateCalculatorTest {

    @Test
    void sigueElCalendarioLegal() {
        assertThat(RetentionRateCalculator.getRate(Year.of(2019))).isEqualByComparingTo("0.10");
        assertThat(RetentionRateCalculator.getRate(Year.of(2024))).isEqualByComparingTo("0.1375");
        assertThat(RetentionRateCalculator.getRate(Year.of(2025))).isEqualByComparingTo("0.145");
        assertThat(RetentionRateCalculator.getRate(Year.of(2026))).isEqualByComparingTo("0.1525");
        assertThat(RetentionRateCalculator.getRate(Year.of(2027))).isEqualByComparingTo("0.16");
        assertThat(RetentionRateCalculator.getRate(Year.of(2028))).isEqualByComparingTo("0.17");
        assertThat(RetentionRateCalculator.getRate(Year.of(2035))).isEqualByComparingTo("0.17");
        assertThat(RetentionRateCalculator.getRate(Year.of(2010))).isEqualByComparingTo("0.10");
    }

    @Test
    void entregaElPorcentaje() {
        assertThat(RetentionRateCalculator.getPercent(Year.of(2026))).isEqualByComparingTo("15.25");
    }
}
