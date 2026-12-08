package com.casrusil.siierpai.modules.integration_chile_data.application;

import com.casrusil.siierpai.modules.integration_chile_data.domain.model.EconomicIndicator;
import com.casrusil.siierpai.modules.integration_chile_data.domain.model.EconomicIndicatorsSnapshot;
import com.casrusil.siierpai.modules.integration_chile_data.domain.model.EconomicIndicatorsSnapshot.Status;
import com.casrusil.siierpai.modules.integration_chile_data.domain.port.out.EconomicIndicatorStore;
import com.casrusil.siierpai.modules.integration_chile_data.domain.port.out.EconomicIndicatorsProvider;
import com.casrusil.siierpai.modules.integration_chile_data.domain.port.out.EconomicIndicatorsSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Indicadores económicos con respaldo honesto (B24).
 *
 * <ol>
 * <li>Si los tres valores guardados se obtuvieron hace menos de
 * {@code app.indicators.refresh-minutes}, se usan sin consultar la fuente.</li>
 * <li>Si no, se consulta mindicador.cl y lo obtenido se guarda con su fecha.</li>
 * <li>Si la fuente falla, se entrega el último valor guardado de cada indicador con su
 * fecha ({@link Status#ULTIMO_CONOCIDO}), o {@link Status#NO_DISPONIBLE} si no hay
 * ninguno. Nunca un valor fijo.</li>
 * </ol>
 *
 * <p>Tras un fallo no se reintenta durante {@code app.indicators.retry-after-failure-minutes}
 * para que el encabezado no espere el timeout en cada página. Si otra petición ya está
 * consultando la fuente, se responde con lo guardado.</p>
 *
 * <p>No usa la caché de Redis: la base es la caché, así que funciona igual sin Redis (B21).</p>
 */
@Service
public class EconomicIndicatorsService implements EconomicIndicatorsProvider {

    private static final Logger log = LoggerFactory.getLogger(EconomicIndicatorsService.class);
    static final List<String> CODES = List.of(EconomicIndicator.UF, EconomicIndicator.DOLAR, EconomicIndicator.UTM);

    private final EconomicIndicatorsSource source;
    private final EconomicIndicatorStore store;
    private final Duration refreshEvery;
    private final Duration retryAfterFailure;
    private final Clock clock;
    private final ReentrantLock fetchLock = new ReentrantLock();
    private volatile Instant lastFailureAt;

    @Autowired
    public EconomicIndicatorsService(EconomicIndicatorsSource source, EconomicIndicatorStore store,
            @Value("${app.indicators.refresh-minutes:60}") long refreshMinutes,
            @Value("${app.indicators.retry-after-failure-minutes:5}") long retryAfterFailureMinutes) {
        this(source, store, Duration.ofMinutes(refreshMinutes), Duration.ofMinutes(retryAfterFailureMinutes),
                Clock.systemUTC());
    }

    EconomicIndicatorsService(EconomicIndicatorsSource source, EconomicIndicatorStore store,
            Duration refreshEvery, Duration retryAfterFailure, Clock clock) {
        this.source = source;
        this.store = store;
        this.refreshEvery = refreshEvery;
        this.retryAfterFailure = retryAfterFailure;
        this.clock = clock;
    }

    @Override
    public EconomicIndicatorsSnapshot current() {
        Map<String, EconomicIndicator> stored = loadStored();
        Instant now = clock.instant();

        if (isFresh(stored, now)) {
            return new EconomicIndicatorsSnapshot(Status.ACTUALIZADO, stored);
        }
        if (lastFailureAt != null && now.isBefore(lastFailureAt.plus(retryAfterFailure))) {
            return fallback(stored);
        }
        if (!fetchLock.tryLock()) {
            // Otra petición está consultando la fuente: no esperar el timeout.
            return isFresh(stored, now) ? new EconomicIndicatorsSnapshot(Status.ACTUALIZADO, stored) : fallback(stored);
        }
        try {
            List<EconomicIndicator> fetched = source.fetchToday();
            store.saveAll(fetched);
            lastFailureAt = null;
            Map<String, EconomicIndicator> merged = new LinkedHashMap<>(stored);
            fetched.forEach(i -> merged.put(i.code(), i));
            Map<String, EconomicIndicator> ordered = ordered(merged);
            boolean complete = fetched.stream().map(EconomicIndicator::code).distinct().count() == CODES.size();
            return new EconomicIndicatorsSnapshot(complete ? Status.ACTUALIZADO : Status.ULTIMO_CONOCIDO, ordered);
        } catch (RuntimeException e) {
            lastFailureAt = now;
            log.warn("Indicadores económicos: {} no disponible ({}); se usa el último valor guardado.",
                    source.name(), e.getMessage());
            return fallback(stored);
        } finally {
            fetchLock.unlock();
        }
    }

    private Map<String, EconomicIndicator> loadStored() {
        Map<String, EconomicIndicator> stored = new LinkedHashMap<>();
        for (String code : CODES) {
            Optional<EconomicIndicator> latest;
            try {
                latest = store.findLatest(code);
            } catch (RuntimeException e) {
                log.warn("Indicadores económicos: no se pudo leer el valor guardado de {} ({})", code,
                        e.getClass().getSimpleName());
                latest = Optional.empty();
            }
            latest.ifPresent(i -> stored.put(code, i));
        }
        return stored;
    }

    private boolean isFresh(Map<String, EconomicIndicator> stored, Instant now) {
        if (stored.size() < CODES.size()) {
            return false;
        }
        return stored.values().stream()
                .allMatch(i -> i.fetchedAt().plus(refreshEvery).isAfter(now));
    }

    private static EconomicIndicatorsSnapshot fallback(Map<String, EconomicIndicator> stored) {
        return stored.isEmpty() ? EconomicIndicatorsSnapshot.unavailable()
                : new EconomicIndicatorsSnapshot(Status.ULTIMO_CONOCIDO, stored);
    }

    private static Map<String, EconomicIndicator> ordered(Map<String, EconomicIndicator> values) {
        Map<String, EconomicIndicator> ordered = new LinkedHashMap<>();
        for (String code : CODES) {
            if (values.containsKey(code)) {
                ordered.put(code, values.get(code));
            }
        }
        return ordered;
    }
}
