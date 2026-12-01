package com.casrusil.siierpai.modules.payroll.domain.model;

import lombok.Builder;
import lombok.Data;
import java.math.BigDecimal;
import java.util.UUID;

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
    /** Usuario del sistema vinculado (para que un USER vea sólo sus liquidaciones). */
    private UUID userId;
    /** Tipo de contrato: INDEFINIDO (por defecto), PLAZO_FIJO, CASA_PARTICULAR. */
    private String contractType;
    /** Fecha de inicio del contrato (antigüedad para AFC 11 años, finiquito y LRE). */
    private java.time.LocalDate hireDate;
    /** Sexo (M/F), exigido por Previred (campo 6). */
    private String gender;
    /** Horas semanales pactadas (horas extra). Si falta, se usa la jornada máxima legal. */
    private Integer weeklyHours;
    /** Asignación de colación mensual (no imponible). */
    private BigDecimal mealAllowance;
    /** Asignación de movilización mensual (no imponible). */
    private BigDecimal transportAllowance;
    /** Plan Isapre pactado en UF (si es Isapre). */
    private BigDecimal isaprePlanUf;
}
