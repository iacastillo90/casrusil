package com.casrusil.siierpai.modules.integration_chile_data.infrastructure.adapter;

import com.casrusil.siierpai.modules.integration_chile_data.domain.model.EconomicIndicator;
import com.casrusil.siierpai.shared.domain.exception.IntegrationException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MindicadorAdapterTest {

    private static final String BODY = """
            {"version":"1.7.0","autor":"mindicador.cl","fecha":"2026-12-07T13:00:00.000Z",
             "uf":{"codigo":"uf","nombre":"Unidad de fomento (UF)","unidad_medida":"Pesos","fecha":"2026-12-07T03:00:00.000Z","valor":39646.13},
             "dolar":{"codigo":"dolar","nombre":"Dólar observado","unidad_medida":"Pesos","fecha":"2026-12-05T03:00:00.000Z","valor":941.2},
             "utm":{"codigo":"utm","nombre":"Unidad Tributaria Mensual (UTM)","unidad_medida":"Pesos","fecha":"2026-12-01T03:00:00.000Z","valor":0}}
            """;

    @Test
    void leeValorYFechaDeLaFuente_descartaValoresEnCero() throws Exception {
        List<EconomicIndicator> parsed = MindicadorAdapter.parse(new ObjectMapper().readTree(BODY), Instant.EPOCH);

        assertEquals(2, parsed.size(), "UTM en 0 no se presenta como dato");
        EconomicIndicator uf = parsed.get(0);
        assertEquals("uf", uf.code());
        assertEquals(new BigDecimal("39646.13"), uf.value());
        assertEquals(LocalDate.of(2026, 12, 7), uf.date(), "03:00Z es la medianoche de Chile");
        assertEquals(LocalDate.of(2026, 12, 5), parsed.get(1).date());
    }

    @Test
    void fuenteQueNoResponde_lanzaIntegrationException_sinValoresDeRespaldo() throws Exception {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        MindicadorAdapter adapter = new MindicadorAdapter("http://127.0.0.1:" + closedPort + "/api",
                Clock.systemUTC());

        assertThrows(IntegrationException.class, adapter::fetchToday);
    }

    @Test
    void fuenteResponde_porHttp() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api", exchange -> {
            byte[] bytes = BODY.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        try {
            MindicadorAdapter adapter = new MindicadorAdapter(
                    "http://127.0.0.1:" + server.getAddress().getPort() + "/api", Clock.systemUTC());
            assertEquals(2, adapter.fetchToday().size());
        } finally {
            server.stop(0);
        }
    }
}
