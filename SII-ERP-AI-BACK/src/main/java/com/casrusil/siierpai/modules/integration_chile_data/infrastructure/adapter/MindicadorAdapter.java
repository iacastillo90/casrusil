package com.casrusil.siierpai.modules.integration_chile_data.infrastructure.adapter;

import com.casrusil.siierpai.modules.integration_chile_data.domain.model.EconomicIndicator;
import com.casrusil.siierpai.modules.integration_chile_data.domain.port.out.EconomicIndicatorsSource;
import com.casrusil.siierpai.shared.domain.exception.IntegrationException;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * Cliente de la API pública de mindicador.cl (indicadores del día).
 *
 * <p>B24: este adaptador sólo lee la fuente. Si no responde, lanza
 * {@link IntegrationException}; ya no inventa valores de respaldo (antes devolvía
 * UF 36.500 y USD 980 fijos). Qué mostrar cuando la fuente falla lo decide
 * {@code EconomicIndicatorsService} con los valores guardados.</p>
 */
@Component
public class MindicadorAdapter implements EconomicIndicatorsSource {

    private static final Logger log = LoggerFactory.getLogger(MindicadorAdapter.class);
    private static final String SOURCE = "mindicador.cl";
    /** Las fechas de mindicador.cl son la medianoche de Chile expresada en UTC. */
    private static final ZoneId CHILE = ZoneId.of("America/Santiago");
    private static final List<String> CODES = List.of(EconomicIndicator.UF, EconomicIndicator.DOLAR,
            EconomicIndicator.UTM);

    private final RestClient restClient;
    private final Clock clock;

    @org.springframework.beans.factory.annotation.Autowired
    public MindicadorAdapter(@Value("${app.indicators.mindicador-url:https://mindicador.cl/api}") String baseUrl) {
        this(baseUrl, Clock.systemUTC());
    }

    MindicadorAdapter(String baseUrl, Clock clock) {
        // Timeouts cortos: el encabezado consulta esto en cada página.
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(5000);
        this.restClient = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
        this.clock = clock;
    }

    @Override
    public String name() {
        return SOURCE;
    }

    @Override
    public List<EconomicIndicator> fetchToday() {
        JsonNode root;
        try {
            root = restClient.get().retrieve().body(JsonNode.class);
        } catch (Exception e) {
            throw new IntegrationException("mindicador.cl no respondió: " + e.getClass().getSimpleName(), e);
        }
        if (root == null || !root.isObject()) {
            throw new IntegrationException("mindicador.cl respondió vacío");
        }
        return parse(root, clock.instant());
    }

    /** Lee uf, dolar y utm con su fecha; descarta los que vengan sin valor válido. */
    static List<EconomicIndicator> parse(JsonNode root, Instant fetchedAt) {
        List<EconomicIndicator> result = new ArrayList<>();
        for (String code : CODES) {
            JsonNode node = root.path(code);
            if (node.isMissingNode() || node.isNull()) {
                continue;
            }
            try {
                BigDecimal value = new BigDecimal(node.path("valor").asText());
                LocalDate date = OffsetDateTime.parse(node.path("fecha").asText())
                        .atZoneSameInstant(CHILE).toLocalDate();
                if (value.signum() > 0) {
                    result.add(new EconomicIndicator(code, value, date, SOURCE, fetchedAt));
                } else {
                    log.warn("mindicador.cl informó {} = {}; se descarta", code, value);
                }
            } catch (RuntimeException e) {
                log.warn("mindicador.cl: no se pudo leer {} ({})", code, e.getMessage());
            }
        }
        if (result.isEmpty()) {
            throw new IntegrationException("mindicador.cl no informó ningún indicador válido");
        }
        return result;
    }
}
