package com.casrusil.siierpai.modules.payroll.domain.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Alta o edición de un empleado (B15). La empresa sale siempre del JWT.
 *
 * @param rut                RUT con dígito verificador (con o sin puntos)
 * @param fullName           nombre completo
 * @param baseSalary         sueldo base mensual en pesos
 * @param afp                AFP: Capital, Cuprum, Habitat, PlanVital, Provida, Modelo o Uno
 * @param healthSystem       Fonasa o el nombre de la Isapre
 * @param isaprePlanUf       plan Isapre pactado en UF (solo Isapre)
 * @param familyLoads        cargas familiares
 * @param contractType       INDEFINIDO (por defecto), PLAZO_FIJO o CASA_PARTICULAR
 * @param hireDate           fecha de inicio del contrato
 * @param gender             M o F (Previred)
 * @param weeklyHours        horas semanales pactadas
 * @param mealAllowance      colación mensual (no imponible)
 * @param transportAllowance movilización mensual (no imponible)
 * @param userId             usuario del sistema a vincular (opcional; debe ser miembro activo de la empresa)
 */
public record EmployeeRequest(
        @NotBlank(message = "El RUT es obligatorio") String rut,
        @NotBlank(message = "El nombre es obligatorio") @Size(max = 255) String fullName,
        @NotNull(message = "El sueldo base es obligatorio")
        @DecimalMin(value = "0", inclusive = false, message = "El sueldo base debe ser mayor que cero") BigDecimal baseSalary,
        @NotBlank(message = "La AFP es obligatoria") String afp,
        @NotBlank(message = "El sistema de salud es obligatorio") @Size(max = 255) String healthSystem,
        @DecimalMin(value = "0", message = "El plan Isapre no puede ser negativo") BigDecimal isaprePlanUf,
        @Min(value = 0, message = "Las cargas familiares no pueden ser negativas") @Max(30) Integer familyLoads,
        String contractType,
        LocalDate hireDate,
        @Pattern(regexp = "(?i)[MF]", message = "El sexo debe ser M o F") String gender,
        @Min(value = 1, message = "Las horas semanales deben ser mayores que cero") @Max(value = 45, message = "Las horas semanales no pueden superar la jornada máxima") Integer weeklyHours,
        @DecimalMin(value = "0", message = "La colación no puede ser negativa") BigDecimal mealAllowance,
        @DecimalMin(value = "0", message = "La movilización no puede ser negativa") BigDecimal transportAllowance,
        UUID userId) {
}
