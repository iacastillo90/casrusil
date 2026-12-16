package com.casrusil.siierpai.modules.fixed_assets.infrastructure.persistence.entity;

import jakarta.persistence.*;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "fixed_assets")
@Data
public class FixedAssetEntity {
    @Id
    private UUID id;
    private String companyId;
    private String name;
    private String category;
    private BigDecimal purchaseValue;
    private LocalDate purchaseDate;
    private BigDecimal currentResidualValue;
    /** Vida útil normal en meses (tabla del SII o la que indicó el contador). */
    private Integer usefulLifeMonths;
    /** NORMAL o ACELERADA (art. 31 N°5 LIR: un tercio de la vida útil normal). */
    @Column(length = 20)
    private String depreciationMethod;
    /** Último mes depreciado (YYYY-MM); evita depreciar dos veces el mismo mes. */
    @Column(length = 7)
    private String lastDepreciationPeriod;
}