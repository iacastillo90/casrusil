package com.casrusil.siierpai.modules.integration_chile_data.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Valor de un indicador económico tal como lo informó la fuente (B24).
 *
 * @param code      código del indicador: {@code uf}, {@code dolar} o {@code utm}
 * @param value     valor en pesos (siempre mayor que cero)
 * @param date      fecha del valor según la fuente (no la fecha de consulta)
 * @param source    fuente, por ejemplo {@code mindicador.cl}
 * @param fetchedAt cuándo se obtuvo de la fuente
 */
public record EconomicIndicator(String code, BigDecimal value, LocalDate date, String source, Instant fetchedAt) {

    public static final String UF = "uf";
    public static final String DOLAR = "dolar";
    public static final String UTM = "utm";

    public EconomicIndicator {
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(value, "value");
        Objects.requireNonNull(date, "date");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(fetchedAt, "fetchedAt");
        if (value.signum() <= 0) {
            throw new IllegalArgumentException("El valor de " + code + " debe ser mayor que cero");
        }
    }
}
