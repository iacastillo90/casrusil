package com.casrusil.siierpai.modules.payroll.domain.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * Alta o modificación de un trabajador.
 *
 * @param healthPlanUf plan de Isapre pactado en UF (vacío en Fonasa)
 */
public record EmployeeRequest(
        @NotBlank @Size(max = 12) String rut,
        @NotBlank @Size(max = 200) String fullName,
        @NotNull @DecimalMin(value = "1") BigDecimal baseSalary,
        @NotBlank @Size(max = 40) String afp,
        @NotBlank @Size(max = 40) String healthSystem,
        @DecimalMin(value = "0") BigDecimal healthPlanUf,
        @Min(0) Integer familyLoads,
        @Size(max = 20) String contractType,
        @DecimalMin(value = "0") BigDecimal nonTaxableAllowance) {
}
