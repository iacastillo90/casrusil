package com.casrusil.siierpai.modules.payroll.domain.dto;

import com.casrusil.siierpai.modules.payroll.domain.model.Employee;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Ficha completa de un empleado (B15): respuesta de alta, edición, detalle, vínculo y
 * {@code /payroll/employee/me}. {@code userId} es el usuario vinculado o {@code null}.
 */
public record EmployeeDetailResponse(
        Long id,
        String rut,
        String fullName,
        BigDecimal baseSalary,
        String afp,
        String healthSystem,
        BigDecimal isaprePlanUf,
        Integer familyLoads,
        String contractType,
        LocalDate hireDate,
        String gender,
        Integer weeklyHours,
        BigDecimal mealAllowance,
        BigDecimal transportAllowance,
        UUID userId) {

    public static EmployeeDetailResponse from(Employee e) {
        return new EmployeeDetailResponse(e.getId(), e.getRut(), e.getFullName(), e.getBaseSalary(), e.getAfp(),
                e.getHealthSystem(), e.getIsaprePlanUf(), e.getFamilyLoads(), e.getContractType(), e.getHireDate(),
                e.getGender(), e.getWeeklyHours(), e.getMealAllowance(), e.getTransportAllowance(), e.getUserId());
    }
}
