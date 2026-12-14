package com.casrusil.siierpai.shared.util;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class ClpFormatTest {

    @Test
    void formateaPesosChilenos() {
        assertThat(ClpFormat.format(new BigDecimal("1190000"))).isEqualTo("$1.190.000");
        assertThat(ClpFormat.format(new BigDecimal("2975000.00"))).isEqualTo("$2.975.000");
        assertThat(ClpFormat.format(new BigDecimal("-500000"))).isEqualTo("-$500.000");
        assertThat(ClpFormat.format(new BigDecimal("999"))).isEqualTo("$999");
        assertThat(ClpFormat.format(null)).isEqualTo("$0");
    }
}
