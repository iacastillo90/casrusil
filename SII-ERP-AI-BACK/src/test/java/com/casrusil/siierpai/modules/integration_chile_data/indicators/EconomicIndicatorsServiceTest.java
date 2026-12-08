package com.casrusil.siierpai.modules.integration_chile_data.indicators;

import com.casrusil.siierpai.modules.integration_chile_data.application.EconomicIndicatorsServiceTestAccess;
import com.casrusil.siierpai.modules.integration_chile_data.domain.model.EconomicIndicator;
import com.casrusil.siierpai.modules.integration_chile_data.domain.model.EconomicIndicatorsSnapshot;
import com.casrusil.siierpai.modules.integration_chile_data.domain.model.EconomicIndicatorsSnapshot.Status;
import com.casrusil.siierpai.modules.integration_chile_data.domain.port.out.EconomicIndicatorStore;
import com.casrusil.siierpai.modules.integration_chile_data.domain.port.out.EconomicIndicatorsProvider;
import com.casrusil.siierpai.modules.integration_chile_data.domain.port.out.EconomicIndicatorsSource;
import com.casrusil.siierpai.shared.domain.exception.IntegrationException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * B24: si mindicador.cl no responde nunca se devuelven valores fijos como reales; se usa
 * el último valor guardado con su fecha o "no disponible".
 */
class EconomicIndicatorsServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-07T15:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final BigDecimal FALLBACK_UF = new BigDecimal("36500.00");
    private static final BigDecimal FALLBACK_USD = new BigDecimal("980.00");

    private final MemoryStore store = new MemoryStore();
    private final FakeSource source = new FakeSource();

    private EconomicIndicatorsProvider service() {
        return EconomicIndicatorsServiceTestAccess.create(source, store, Duration.ofMinutes(60),
                Duration.ofMinutes(5), CLOCK);
    }

    @Test
    void sinFuenteNiValoresGuardados_noDisponibleYSinValores() {
        source.fail = true;

        EconomicIndicatorsSnapshot snapshot = service().current();

        assertEquals(Status.NO_DISPONIBLE, snapshot.status());
        assertTrue(snapshot.indicators().isEmpty());
        assertNull(snapshot.valueOf(EconomicIndicator.UF));
        assertNull(snapshot.valueOf(EconomicIndicator.DOLAR));
        assertNull(snapshot.valueOf(EconomicIndicator.UTM));
    }

    @Test
    void fuenteCaida_devuelveElUltimoValorGuardadoConSuFecha_nuncaElFijo() {
        LocalDate friday = LocalDate.of(2026, 12, 4);
        Instant fetchedFriday = Instant.parse("2026-12-04T12:00:00Z");
        store.saveAll(List.of(
                new EconomicIndicator("uf", new BigDecimal("39646.13"), friday, "mindicador.cl", fetchedFriday),
                new EconomicIndicator("dolar", new BigDecimal("941.20"), friday, "mindicador.cl", fetchedFriday),
                new EconomicIndicator("utm", new BigDecimal("69751"), LocalDate.of(2026, 12, 1), "mindicador.cl",
                        fetchedFriday)));
        source.fail = true;

        EconomicIndicatorsSnapshot snapshot = service().current();

        assertEquals(Status.ULTIMO_CONOCIDO, snapshot.status());
        assertEquals(new BigDecimal("39646.13"), snapshot.valueOf("uf"));
        assertEquals(friday, snapshot.get("uf").orElseThrow().date());
        assertEquals(new BigDecimal("69751"), snapshot.valueOf("utm"));
        assertFalse(FALLBACK_UF.equals(snapshot.valueOf("uf")));
        assertFalse(FALLBACK_USD.equals(snapshot.valueOf("dolar")));
    }

    @Test
    void fuenteResponde_guardaConLaFechaDeLaFuente() {
        source.values = List.of(
                new EconomicIndicator("uf", new BigDecimal("39700.50"), LocalDate.of(2026, 12, 7), "mindicador.cl", NOW),
                new EconomicIndicator("dolar", new BigDecimal("950.10"), LocalDate.of(2026, 12, 7), "mindicador.cl", NOW),
                new EconomicIndicator("utm", new BigDecimal("69751"), LocalDate.of(2026, 12, 1), "mindicador.cl", NOW));

        EconomicIndicatorsSnapshot snapshot = service().current();

        assertEquals(Status.ACTUALIZADO, snapshot.status());
        assertEquals(new BigDecimal("39700.50"), snapshot.valueOf("uf"));
        assertEquals(3, store.rows.size());
        assertEquals(LocalDate.of(2026, 12, 1), store.findLatest("utm").orElseThrow().date());
    }

    @Test
    void valoresRecientes_noConsultaLaFuente() {
        Instant recent = NOW.minus(Duration.ofMinutes(10));
        store.saveAll(List.of(
                new EconomicIndicator("uf", new BigDecimal("39700.50"), LocalDate.of(2026, 12, 7), "mindicador.cl", recent),
                new EconomicIndicator("dolar", new BigDecimal("950.10"), LocalDate.of(2026, 12, 7), "mindicador.cl", recent),
                new EconomicIndicator("utm", new BigDecimal("69751"), LocalDate.of(2026, 12, 1), "mindicador.cl", recent)));

        EconomicIndicatorsSnapshot snapshot = service().current();

        assertEquals(Status.ACTUALIZADO, snapshot.status());
        assertEquals(0, source.calls.get());
    }

    @Test
    void trasUnFallo_noReintentaHastaQuePaseLaEspera() {
        source.fail = true;
        EconomicIndicatorsProvider service = service();

        service.current();
        service.current();
        service.current();

        assertEquals(1, source.calls.get(), "el encabezado no espera el timeout en cada página");
    }

    @Test
    void fuenteSinUtm_marcaUltimoConocidoYNoInventaLaUtm() {
        source.values = List.of(
                new EconomicIndicator("uf", new BigDecimal("39700.50"), LocalDate.of(2026, 12, 7), "mindicador.cl", NOW),
                new EconomicIndicator("dolar", new BigDecimal("950.10"), LocalDate.of(2026, 12, 7), "mindicador.cl", NOW));

        EconomicIndicatorsSnapshot snapshot = service().current();

        assertEquals(Status.ULTIMO_CONOCIDO, snapshot.status());
        assertNull(snapshot.valueOf("utm"));
        assertEquals(Map.of("uf", new BigDecimal("39700.50"), "dolar", new BigDecimal("950.10")),
                service().getIndicators(LocalDate.now()));
    }

    // ------------------------------------------------------------------

    static final class FakeSource implements EconomicIndicatorsSource {
        boolean fail;
        List<EconomicIndicator> values = List.of();
        final AtomicInteger calls = new AtomicInteger();

        @Override
        public String name() {
            return "mindicador.cl";
        }

        @Override
        public List<EconomicIndicator> fetchToday() {
            calls.incrementAndGet();
            if (fail) {
                throw new IntegrationException("mindicador.cl no respondió: SocketTimeoutException");
            }
            return values;
        }
    }

    static final class MemoryStore implements EconomicIndicatorStore {
        final Map<String, EconomicIndicator> rows = new HashMap<>();

        @Override
        public void saveAll(Collection<EconomicIndicator> indicators) {
            for (EconomicIndicator i : new ArrayList<>(indicators)) {
                rows.put(i.code() + "|" + i.date(), i);
            }
        }

        @Override
        public Optional<EconomicIndicator> findLatest(String code) {
            return rows.values().stream().filter(i -> i.code().equals(code))
                    .max((a, b) -> a.date().compareTo(b.date()));
        }
    }
}
