package com.casrusil.siierpai.modules.integration_chile_data.infrastructure.web;

import com.casrusil.siierpai.modules.integration_chile_data.domain.model.EconomicIndicator;
import com.casrusil.siierpai.modules.integration_chile_data.domain.model.EconomicIndicatorsSnapshot;
import com.casrusil.siierpai.modules.integration_chile_data.domain.port.out.EconomicIndicatorsProvider;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Indicadores económicos para el encabezado y el panel.
 *
 * <p>B24/B21: siempre responde 200. Si la fuente no respondió, los valores son los
 * últimos guardados con su fecha ({@code status = ULTIMO_CONOCIDO}) o {@code null}
 * ({@code status = NO_DISPONIBLE}); nunca valores fijos presentados como reales.</p>
 */
@RestController
@RequestMapping("/api/v1/integration/indicators")
@PreAuthorize("isAuthenticated()")
public class EconomicIndicatorsController {

    private static final DateTimeFormatter CL_DATE = DateTimeFormatter.ofPattern("dd-MM-yyyy");

    private final EconomicIndicatorsProvider indicatorsProvider;

    public EconomicIndicatorsController(EconomicIndicatorsProvider indicatorsProvider) {
        this.indicatorsProvider = indicatorsProvider;
    }

    /**
     * Indicador individual.
     *
     * @param code   {@code uf}, {@code usd} o {@code utm}
     * @param value  valor en pesos
     * @param date   fecha del valor según la fuente
     * @param status {@code ACTUALIZADO} o {@code ULTIMO_CONOCIDO}
     */
    public record IndicatorValue(String code, BigDecimal value, LocalDate date, String status) {
    }

    /**
     * Respuesta de {@code GET /today}. {@code uf}, {@code usd} y {@code utm} se mantienen
     * en la raíz por compatibilidad con el front; son {@code null} si no hay valor.
     */
    public record IndicatorsTodayResponse(
            BigDecimal uf,
            BigDecimal usd,
            BigDecimal utm,
            String status,
            String source,
            LocalDate date,
            Instant fetchedAt,
            String message,
            List<IndicatorValue> indicators) {
    }

    /** GET /api/v1/integration/indicators/today */
    @GetMapping("/today")
    public ResponseEntity<IndicatorsTodayResponse> getIndicatorsToday() {
        return ResponseEntity.ok(toResponse(indicatorsProvider.current()));
    }

    static IndicatorsTodayResponse toResponse(EconomicIndicatorsSnapshot snapshot) {
        String itemStatus = snapshot.status() == EconomicIndicatorsSnapshot.Status.ACTUALIZADO
                ? "ACTUALIZADO" : "ULTIMO_CONOCIDO";
        List<IndicatorValue> items = snapshot.indicators().values().stream()
                .map(i -> new IndicatorValue(publicCode(i.code()), i.value(), i.date(), itemStatus))
                .toList();
        String source = snapshot.indicators().values().stream().map(EconomicIndicator::source)
                .findFirst().orElse(null);
        LocalDate date = snapshot.get(EconomicIndicator.UF).map(EconomicIndicator::date)
                .or(snapshot::latestDate).orElse(null);
        return new IndicatorsTodayResponse(
                snapshot.valueOf(EconomicIndicator.UF),
                snapshot.valueOf(EconomicIndicator.DOLAR),
                snapshot.valueOf(EconomicIndicator.UTM),
                snapshot.status().name(),
                source,
                date,
                snapshot.lastFetchedAt().orElse(null),
                message(snapshot, date),
                items);
    }

    private static String message(EconomicIndicatorsSnapshot snapshot, LocalDate date) {
        return switch (snapshot.status()) {
            case ACTUALIZADO -> null;
            case ULTIMO_CONOCIDO -> {
                String missing = missing(snapshot);
                yield "Último valor conocido" + (date != null ? " (" + CL_DATE.format(date) + ")" : "")
                        + ": mindicador.cl no respondió."
                        + (missing.isEmpty() ? "" : " Sin dato de " + missing + ".");
            }
            case NO_DISPONIBLE -> "Indicadores no disponibles: mindicador.cl no respondió y no hay valores guardados.";
        };
    }

    private static String missing(EconomicIndicatorsSnapshot snapshot) {
        return List.of(EconomicIndicator.UF, EconomicIndicator.DOLAR, EconomicIndicator.UTM).stream()
                .filter(c -> snapshot.get(c).isEmpty())
                .map(c -> publicCode(c).toUpperCase())
                .reduce((a, b) -> a + ", " + b).orElse("");
    }

    private static String publicCode(String code) {
        return EconomicIndicator.DOLAR.equals(code) ? "usd" : code;
    }
}
