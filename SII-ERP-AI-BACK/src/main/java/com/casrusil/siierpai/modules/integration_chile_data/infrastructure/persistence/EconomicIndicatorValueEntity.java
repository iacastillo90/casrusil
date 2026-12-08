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
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;

/** Fila de {@code economic_indicator_values} (V15, B24). */
@Entity
@Table(name = "economic_indicator_values")
@IdClass(EconomicIndicatorValueEntity.Key.class)
@Getter
@Setter
@NoArgsConstructor
public class EconomicIndicatorValueEntity {

    @Id
    @Column(name = "code", length = 16)
    private String code;

    @Id
    @Column(name = "value_date")
    private LocalDate valueDate;

    @Column(name = "value", precision = 19, scale = 4, nullable = false)
    private BigDecimal value;

    @Column(name = "source", length = 64, nullable = false)
    private String source;

    @Column(name = "fetched_at", nullable = false)
    private Instant fetchedAt;

    @Getter
    @Setter
    @NoArgsConstructor
    public static class Key implements Serializable {
        private String code;
        private LocalDate valueDate;

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(code, k.code) && Objects.equals(valueDate, k.valueDate);
        }

        @Override
        public int hashCode() {
            return Objects.hash(code, valueDate);
        }
    }
}
