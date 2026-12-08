package com.casrusil.siierpai.modules.integration_chile_data.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Indicadores económicos disponibles en este momento, con su procedencia (B24).
 *
 * <p>Nunca contiene valores inventados: un indicador que no se pudo obtener ni está
 * guardado simplemente no aparece.</p>
 *
 * @param status     estado del conjunto
 * @param indicators valores por código ({@code uf}, {@code dolar}, {@code utm})
 */
public record EconomicIndicatorsSnapshot(Status status, Map<String, EconomicIndicator> indicators) {

    /** Estado de los indicadores entregados. */
    public enum Status {
        /** Obtenidos de la fuente dentro de la ventana de refresco. */
        ACTUALIZADO,
        /** La fuente no respondió: se entrega el último valor guardado, con su fecha. */
        ULTIMO_CONOCIDO,
        /** La fuente no respondió y no hay ningún valor guardado. */
        NO_DISPONIBLE
    }

    public EconomicIndicatorsSnapshot {
        indicators = Collections.unmodifiableMap(new LinkedHashMap<>(indicators));
    }

    public static EconomicIndicatorsSnapshot unavailable() {
        return new EconomicIndicatorsSnapshot(Status.NO_DISPONIBLE, Map.of());
    }

    public Optional<EconomicIndicator> get(String code) {
        return Optional.ofNullable(indicators.get(code));
    }

    /** Valor del indicador o {@code null} si no está disponible. */
    public BigDecimal valueOf(String code) {
        EconomicIndicator indicator = indicators.get(code);
        return indicator == null ? null : indicator.value();
    }

    /** Fecha más reciente entre los valores entregados, si hay alguno. */
    public Optional<LocalDate> latestDate() {
        return indicators.values().stream().map(EconomicIndicator::date).max(LocalDate::compareTo);
    }

    /** Última vez que alguno de los valores se obtuvo de la fuente. */
    public Optional<Instant> lastFetchedAt() {
        return indicators.values().stream().map(EconomicIndicator::fetchedAt).max(Instant::compareTo);
    }
}
