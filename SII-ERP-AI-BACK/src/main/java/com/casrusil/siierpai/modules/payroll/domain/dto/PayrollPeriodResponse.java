package com.casrusil.siierpai.modules.payroll.domain.dto;

import java.math.BigDecimal;

public record PayrollPeriodResponse(
        Long id,
        String period,
        BigDecimal ufValue,
        BigDecimal utmValue,
        BigDecimal minimumWage,
        boolean closed) {
}
