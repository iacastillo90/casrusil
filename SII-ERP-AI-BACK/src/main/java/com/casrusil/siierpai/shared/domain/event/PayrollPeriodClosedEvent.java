package com.casrusil.siierpai.shared.domain.event;

import java.math.BigDecimal;
import java.time.YearMonth;

/**
 * Se publica al cerrar un período de remuneraciones, con los totales que contabilidad necesita
 * para el asiento de la nómina. Se emite una sola vez por período (al cierre, no en cada
 * recálculo), así el asiento no se duplica.
 *
 * @param companyId              empresa
 * @param periodId               id del período de remuneraciones
 * @param period                 mes de la nómina
 * @param taxableIncome          total imponible (sueldo base + gratificación)
 * @param nonTaxableIncome       asignaciones no imponibles (colación, movilización)
 * @param afp                    cotizaciones AFP de los trabajadores
 * @param health                 cotizaciones de salud de los trabajadores
 * @param workerUnemployment     seguro de cesantía de los trabajadores
 * @param singleTax              impuesto único retenido
 * @param netSalary              líquido a pagar
 * @param employerContributions  aportes del empleador (SIS, reforma, cesantía, mutual)
 */
public record PayrollPeriodClosedEvent(
        String companyId,
        Long periodId,
        YearMonth period,
        BigDecimal taxableIncome,
        BigDecimal nonTaxableIncome,
        BigDecimal afp,
        BigDecimal health,
        BigDecimal workerUnemployment,
        BigDecimal singleTax,
        BigDecimal netSalary,
        BigDecimal employerContributions) {
}
