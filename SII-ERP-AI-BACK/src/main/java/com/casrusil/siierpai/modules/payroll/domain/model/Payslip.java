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
    
    // Haberes
    private BigDecimal baseSalary;
    private BigDecimal gratification;
    private BigDecimal taxableIncome; // Total Imponible
    private BigDecimal nonTaxableIncome; // Movilización, Colación, etc.
    
    // Descuentos Legales
    private BigDecimal afpDiscount;
    private BigDecimal healthDiscount;
    private BigDecimal unemploymentInsurance; // AFC
    private BigDecimal singleTax; // Impuesto Único 2da Categoría
    
    // Detalle (nuevos)
    private Integer workedDays;
    private BigDecimal overtimeHours;
    private BigDecimal overtimePay;
    private BigDecimal otherTaxableIncome;
    private BigDecimal mealAllowance;
    private BigDecimal transportAllowance;
    private BigDecimal familyAllowance;
    private String familyAllowanceBracket; // A, B, C, D
    private BigDecimal afpTaxableBase;    // imponible con tope AFP/salud
    private BigDecimal afcTaxableBase;    // imponible con tope AFC
    private BigDecimal healthLegalDiscount; // 7% legal (rebajable del impuesto)
    private BigDecimal taxBase;           // base del impuesto único

    // Aportes del empleador (no se descuentan al trabajador)
    private BigDecimal employerAfc;
    private BigDecimal employerSis;
    private BigDecimal employerAfpIndividual;
    private BigDecimal employerLifeExpectancy;
    private BigDecimal employerProtectedReturn;

    // Totales
    private BigDecimal totalDiscounts;
    private BigDecimal netSalary; // Sueldo Líquido a pagar
}
