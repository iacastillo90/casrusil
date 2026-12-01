package com.casrusil.siierpai.modules.payroll.infrastructure.persistence.entity;

import jakarta.persistence.*;
import lombok.*;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "pay_employees")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EntityListeners(AuditingEntityListener.class)
public class EmployeeEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    
    @Column(nullable = false)
    private String companyId;
    
    @Column(nullable = false)
    private String rut;

    @jakarta.persistence.Column(name = "user_id")
    private java.util.UUID userId;
    
    @Column(nullable = false)
    private String fullName;
    
    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal baseSalary;
    
    @Column(nullable = false)
    private String afp;
    
    @Column(nullable = false)
    private String healthSystem;
    
    @Column(precision = 19, scale = 4)
    private BigDecimal healthPercentage;
    
    private Integer familyLoads;

    @Column(name = "contract_type", length = 32)
    private String contractType;

    @Column(name = "hire_date")
    private java.time.LocalDate hireDate;

    @Column(name = "gender", length = 1)
    private String gender;

    @Column(name = "weekly_hours")
    private Integer weeklyHours;

    @Column(name = "meal_allowance", precision = 19, scale = 4)
    private BigDecimal mealAllowance;

    @Column(name = "transport_allowance", precision = 19, scale = 4)
    private BigDecimal transportAllowance;

    @Column(name = "isapre_plan_uf", precision = 19, scale = 4)
    private BigDecimal isaprePlanUf;
    
    @CreatedDate
    @Column(updatable = false)
    private LocalDateTime createdAt;
    
    @LastModifiedDate
    private LocalDateTime updatedAt;
}
