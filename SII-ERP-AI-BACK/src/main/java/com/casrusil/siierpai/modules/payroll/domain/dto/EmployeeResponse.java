package com.casrusil.siierpai.modules.payroll.domain.dto;

import com.casrusil.siierpai.modules.payroll.domain.model.Employee;

import java.math.BigDecimal;

/**
 * Empleado expuesto al front (contrato de /payroll/employees).
 *
 * @param id     identificador
 * @param name   nombre completo
 * @param rut    RUT
 * @param base   sueldo base
 * @param afp    AFP
 * @param isapre sistema de salud (Fonasa/Isapre)
 * @param userId usuario del sistema vinculado (B15), o {@code null}
 */
public record EmployeeResponse(
        Long id,
        String name,
        String rut,
        BigDecimal base,
        String afp,
        String isapre,
        java.util.UUID userId) {

    /** Constructor previo a B15 (sin usuario vinculado). */
    public EmployeeResponse(Long id, String name, String rut, BigDecimal base, String afp, String isapre) {
        this(id, name, rut, base, afp, isapre, null);
    }

    public static EmployeeResponse from(Employee employee) {
        return new EmployeeResponse(
                employee.getId(),
                employee.getFullName(),
                employee.getRut(),
                employee.getBaseSalary(),
                employee.getAfp(),
                employee.getHealthSystem(),
                employee.getUserId());
    }
}
