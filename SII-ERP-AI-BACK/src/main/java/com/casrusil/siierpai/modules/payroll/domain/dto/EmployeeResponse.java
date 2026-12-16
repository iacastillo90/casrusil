package com.casrusil.siierpai.modules.payroll.domain.dto;

import java.math.BigDecimal;

public record EmployeeResponse(
        Long id,
        String rut,
        String fullName,
        BigDecimal baseSalary,
        String afp,
        String healthSystem,
        BigDecimal healthPlanUf,
        Integer familyLoads,
        String contractType,
        BigDecimal nonTaxableAllowance,
        boolean active,
        boolean afpRecognized,
        /** Usuario vinculado para ver sus propias liquidaciones; null si no tiene. */
        String userId) {
}
