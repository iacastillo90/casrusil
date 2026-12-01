package com.casrusil.siierpai.modules.payroll.domain.model;

import java.math.BigDecimal;

/**
 * Datos variables del mes para un trabajador.
 *
 * @param employeeId         id del trabajador
 * @param workedDays         días trabajados (0–30); por defecto 30
 * @param overtimeHours      horas extraordinarias del mes
 * @param otherTaxableIncome bonos u otras remuneraciones imponibles del mes
 */
public record PayrollVariables(Long employeeId, Integer workedDays, BigDecimal overtimeHours, BigDecimal otherTaxableIncome) {

    public static PayrollVariables none(Long employeeId) {
        return new PayrollVariables(employeeId, null, null, null);
    }
}
