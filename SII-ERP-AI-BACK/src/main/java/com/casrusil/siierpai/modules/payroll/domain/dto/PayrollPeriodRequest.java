package com.casrusil.siierpai.modules.payroll.domain.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/**
 * Apertura (o actualización, mientras esté abierto) de un período de remuneraciones.
 * UF y UTM son las del mes según el SII; el ingreso mínimo es el vigente en ese mes.
 */
public record PayrollPeriodRequest(
        @Min(2000) @Max(2100) int year,
        @Min(1) @Max(12) int month,
        @NotNull @DecimalMin("1") BigDecimal ufValue,
        @NotNull @DecimalMin("1") BigDecimal utmValue,
        @NotNull @DecimalMin("1") BigDecimal minimumWage) {
}
