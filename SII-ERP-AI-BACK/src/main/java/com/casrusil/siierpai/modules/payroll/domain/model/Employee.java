package com.casrusil.siierpai.modules.payroll.domain.model;

import lombok.Builder;
import lombok.Data;
import java.math.BigDecimal;

@Data
@Builder
public class Employee {
    private Long id;
    private String companyId;
    private String rut;
    private String fullName;
    private BigDecimal baseSalary;
    private String afp; // Habitat, Provida, etc.
    private String healthSystem; // Fonasa, Isapre
    private BigDecimal healthPercentage; // e.g., 7% default or UF agreed for Isapre
    private Integer familyLoads;
    /** INDEFINIDO o PLAZO_FIJO (ver {@link ContractType}); define el Seguro de Cesantía. */
    private String contractType;
    /** Colación y movilización mensual: no imponible ni tributable. */
    private BigDecimal nonTaxableAllowance;
    /** false cuando el trabajador ya no está en la empresa: no entra en la nómina. */
    @Builder.Default
    private boolean active = true;
    /** Usuario del sistema que corresponde a este trabajador (autoservicio de liquidaciones). */
    private String userId;
}
