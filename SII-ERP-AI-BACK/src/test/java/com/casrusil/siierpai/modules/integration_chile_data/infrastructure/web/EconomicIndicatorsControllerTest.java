package com.casrusil.siierpai.modules.integration_chile_data.infrastructure.web;

import com.casrusil.siierpai.modules.integration_chile_data.domain.model.EconomicIndicator;
import com.casrusil.siierpai.modules.integration_chile_data.domain.model.EconomicIndicatorsSnapshot;
import com.casrusil.siierpai.modules.integration_chile_data.domain.model.EconomicIndicatorsSnapshot.Status;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EconomicIndicatorsControllerTest {

    @Test
    void noDisponible_respondeNulosYMensaje_sinFuenteFalsa() {
        var controller = new EconomicIndicatorsController(EconomicIndicatorsSnapshot::unavailable);

        var response = controller.getIndicatorsToday();

        assertEquals(200, response.getStatusCode().value());
        var body = response.getBody();
        assertNull(body.uf());
        assertNull(body.usd());
        assertNull(body.utm());
        assertNull(body.source(), "sin valores no se atribuye nada a mindicador.cl");
        assertEquals("NO_DISPONIBLE", body.status());
        assertTrue(body.message().contains("no disponibles"));
    }

    @Test
    void ultimoConocido_llevaLaFechaDelValor() {
        Map<String, EconomicIndicator> values = new LinkedHashMap<>();
        Instant fetched = Instant.parse("2026-12-04T12:00:00Z");
        values.put("uf", new EconomicIndicator("uf", new BigDecimal("39646.13"), LocalDate.of(2026, 12, 4),
                "mindicador.cl", fetched));
        values.put("dolar", new EconomicIndicator("dolar", new BigDecimal("941.20"), LocalDate.of(2026, 12, 4),
                "mindicador.cl", fetched));
        var controller = new EconomicIndicatorsController(
                () -> new EconomicIndicatorsSnapshot(Status.ULTIMO_CONOCIDO, values));

        var body = controller.getIndicatorsToday().getBody();

        assertEquals(new BigDecimal("39646.13"), body.uf());
        assertEquals(new BigDecimal("941.20"), body.usd());
        assertNull(body.utm(), "la UTM que falta no se muestra como 0");
        assertEquals(LocalDate.of(2026, 12, 4), body.date());
        assertEquals("ULTIMO_CONOCIDO", body.status());
        assertEquals("Último valor conocido (04-12-2026): mindicador.cl no respondió. Sin dato de UTM.",
                body.message());
        assertEquals("usd", body.indicators().get(1).code());
    }
}
