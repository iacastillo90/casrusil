package com.casrusil.siierpai.modules.integration_chile_data.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "income_tax_brackets")
@Getter
@Setter
@NoArgsConstructor
public class IncomeTaxBracketEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "valid_from", nullable = false)
    private LocalDate validFrom;

    @Column(name = "lower_utm", precision = 10, scale = 4, nullable = false)
    private BigDecimal lowerUtm;

    @Column(name = "upper_utm", precision = 10, scale = 4)
    private BigDecimal upperUtm;

    @Column(name = "factor", precision = 7, scale = 4, nullable = false)
    private BigDecimal factor;

    @Column(name = "rebate_utm", precision = 10, scale = 4, nullable = false)
    private BigDecimal rebateUtm;

    @Column(name = "source", length = 1000, nullable = false)
    private String source;
}
