package com.casrusil.siierpai.modules.integration_chile_data.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "legal_parameters")
@IdClass(LegalParameterEntity.Key.class)
@Getter
@Setter
@NoArgsConstructor
public class LegalParameterEntity {

    @Id
    @Column(name = "code", length = 64)
    private String code;

    @Id
    @Column(name = "valid_from")
    private LocalDate validFrom;

    @Column(name = "value", precision = 19, scale = 6, nullable = false)
    private BigDecimal value;

    @Column(name = "unit", length = 16, nullable = false)
    private String unit;

    @Column(name = "source", length = 1000, nullable = false)
    private String source;

    /** Valor inferido o derivado, sin confirmar tal cual en la fuente. No bloquea el cálculo. */
    @Column(name = "pending", nullable = false)
    private boolean pending;

    /**
     * Último día de vigencia, si la fuente lo fija (V14). Vacío: rige hasta que
     * se cargue un valor posterior. Pasada esta fecha no hay valor (422).
     */
    @Column(name = "valid_to")
    private LocalDate validTo;

    @Getter
    @Setter
    @NoArgsConstructor
    public static class Key implements Serializable {
        private String code;
        private LocalDate validFrom;

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && java.util.Objects.equals(code, k.code)
                    && java.util.Objects.equals(validFrom, k.validFrom);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(code, validFrom);
        }
    }
}
