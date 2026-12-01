package com.casrusil.siierpai.modules.payroll.infrastructure.persistence.entity;

import jakarta.persistence.*;
import lombok.*;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "pay_payslips")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EntityListeners(AuditingEntityListener.class)
public class PayslipEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    
    @Column(nullable = false)
    private String companyId;
    
    @Column(nullable = false)
    private UUID employeeId;
    
    @Column(nullable = false)
    private Long periodId;
    
    @Column(precision = 19, scale = 4)
    private BigDecimal baseSalary;
    
    @Column(precision = 19, scale = 4)
    private BigDecimal gratification;
    
    @Column(precision = 19, scale = 4)
    private BigDecimal taxableIncome;
    
    @Column(precision = 19, scale = 4)
    private BigDecimal nonTaxableIncome;
    
    @Column(precision = 19, scale = 4)
    private BigDecimal afpDiscount;
    
    @Column(precision = 19, scale = 4)
    private BigDecimal healthDiscount;
    
    @Column(precision = 19, scale = 4)
    private BigDecimal unemploymentInsurance;
    
    @Column(precision = 19, scale = 4)
    private BigDecimal singleTax;
    
    @Column(precision = 19, scale = 4)
    private BigDecimal totalDiscounts;
    
    @Column(precision = 19, scale = 4)
    private BigDecimal netSalary;
    
    @Column(name = "worked_days")
    private Integer workedDays;

    @Column(name = "overtime_hours", precision = 10, scale = 2)
    private BigDecimal overtimeHours;

    @Column(name = "overtime_pay", precision = 19, scale = 4)
    private BigDecimal overtimePay;

    @Column(name = "other_taxable_income", precision = 19, scale = 4)
    private BigDecimal otherTaxableIncome;

    @Column(name = "meal_allowance", precision = 19, scale = 4)
    private BigDecimal mealAllowance;

    @Column(name = "transport_allowance", precision = 19, scale = 4)
    private BigDecimal transportAllowance;

    @Column(name = "family_allowance", precision = 19, scale = 4)
    private BigDecimal familyAllowance;

    @Column(name = "family_allowance_bracket", length = 1)
    private String familyAllowanceBracket;

    @Column(name = "afp_taxable_base", precision = 19, scale = 4)
    private BigDecimal afpTaxableBase;

    @Column(name = "afc_taxable_base", precision = 19, scale = 4)
    private BigDecimal afcTaxableBase;

    @Column(name = "health_legal_discount", precision = 19, scale = 4)
    private BigDecimal healthLegalDiscount;

    @Column(name = "tax_base", precision = 19, scale = 4)
    private BigDecimal taxBase;

    @Column(name = "employer_afc", precision = 19, scale = 4)
    private BigDecimal employerAfc;

    @Column(name = "employer_sis", precision = 19, scale = 4)
    private BigDecimal employerSis;

    @Column(name = "employer_afp_individual", precision = 19, scale = 4)
    private BigDecimal employerAfpIndividual;

    @Column(name = "employer_life_expectancy", precision = 19, scale = 4)
    private BigDecimal employerLifeExpectancy;

    @Column(name = "employer_protected_return", precision = 19, scale = 4)
    private BigDecimal employerProtectedReturn;

    @CreatedDate
    @Column(updatable = false)
    private LocalDateTime createdAt;
}
