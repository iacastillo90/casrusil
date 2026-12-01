package com.casrusil.siierpai.modules.payroll.domain.dto;

import lombok.Builder;
import lombok.Data;
import java.math.BigDecimal;

@Data
@Builder
public class PayslipResponse {
    private Long id;
    private String employeeName;
    private String rut;
    private String period; // YYYY-MM
    private BigDecimal taxableIncome;
    private BigDecimal nonTaxableIncome;
    private BigDecimal totalDiscounts;
    private BigDecimal netSalary;

    // Detalle de la liquidación (aditivo; el front puede ignorarlo)
    private Integer workedDays;
    private BigDecimal baseSalary;
    private BigDecimal overtimePay;
    private BigDecimal otherTaxableIncome;
    private BigDecimal gratification;
    private BigDecimal mealAllowance;
    private BigDecimal transportAllowance;
    private BigDecimal familyAllowance;
    private BigDecimal afpDiscount;
    private BigDecimal healthDiscount;
    private BigDecimal unemploymentInsurance;
    private BigDecimal taxBase;
    private BigDecimal singleTax;
    private BigDecimal employerAfc;
    private BigDecimal employerSis;
    private BigDecimal employerAfpIndividual;
    private BigDecimal employerLifeExpectancy;
    private BigDecimal employerProtectedReturn;
}
