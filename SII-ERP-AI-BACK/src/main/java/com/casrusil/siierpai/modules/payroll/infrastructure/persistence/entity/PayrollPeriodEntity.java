package com.casrusil.siierpai.modules.payroll.infrastructure.persistence.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.YearMonth;

@Entity
@Table(name = "pay_periods")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PayrollPeriodEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    
    @Column(nullable = false)
    private String companyId;

    /**
     * Mes de la nómina como texto "AAAA-MM". Antes se guardaba el objeto YearMonth serializado
     * (bytea), ilegible desde SQL; la columna antigua {@code period} queda sin uso.
     */
    @Column(name = "period_month", length = 7, nullable = false)
    @Convert(converter = YearMonthStringConverter.class)
    private YearMonth period;
    
    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal ufValue;
    
    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal utmValue;

    @Column(name = "minimum_wage", precision = 19, scale = 4)
    private BigDecimal minimumWage;
    
    @Column(nullable = false)
    private boolean isClosed;
}
