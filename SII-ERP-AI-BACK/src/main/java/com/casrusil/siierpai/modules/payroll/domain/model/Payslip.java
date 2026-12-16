package com.casrusil.siierpai.modules.payroll.domain.model;

import lombok.Builder;
import lombok.Data;
import java.math.BigDecimal;
import java.util.UUID;

@Data
@Builder
public class Payslip {
    private Long id;
    private String companyId;
    private UUID employeeId;
    private Long periodId;
    /** Id numérico del trabajador (employeeId es un UUID derivado de este). */
    private Long employeeRef;
    
    // Haberes
    private BigDecimal baseSalary;
    private BigDecimal gratification;
    private BigDecimal taxableIncome; // Total Imponible
    private BigDecimal nonTaxableIncome; // Movilización, Colación, etc.
    private BigDecimal pensionTaxableBase; // Imponible AFP/salud con tope en UF
    private BigDecimal unemploymentTaxableBase; // Imponible Seguro de Cesantía con tope en UF
    
    // Descuentos Legales
    private BigDecimal afpDiscount;
    private BigDecimal healthDiscount;
    private BigDecimal unemploymentInsurance; // AFC
    private BigDecimal singleTax; // Impuesto Único 2da Categoría
    
    // Totales
    private BigDecimal totalDiscounts;
    private BigDecimal netSalary; // Sueldo Líquido a pagar

    // Aportes del empleador (no se descuentan al trabajador)
    private BigDecimal employerSis; // Seguro de Invalidez y Sobrevivencia
    private BigDecimal employerPension; // Cotización adicional reforma de pensiones (Ley 21.735)
    private BigDecimal employerUnemployment; // Seguro de Cesantía, parte empleador
    private BigDecimal employerMutual; // Ley 16.744
    private BigDecimal employerCost; // Costo total del trabajador para la empresa
}
