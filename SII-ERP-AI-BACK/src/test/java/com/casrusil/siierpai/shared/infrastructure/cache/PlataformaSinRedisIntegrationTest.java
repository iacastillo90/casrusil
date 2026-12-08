package com.casrusil.siierpai.shared.infrastructure.cache;

import com.casrusil.siierpai.modules.integration_chile_data.domain.port.out.EconomicIndicatorsSource;
import com.casrusil.siierpai.shared.domain.exception.IntegrationException;
import com.casrusil.siierpai.shared.test.BaseIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * B25 + B21 + B24 con el contexto completo, Postgres real y Redis apagado.
 *
 * <ul>
 * <li>B25: la conexión usa {@code spring.data.redis.*} (aquí un host y puerto sin Redis).</li>
 * <li>B21: {@code /integration/indicators/today} responde 200 sin Redis y un método
 * {@code @Cacheable} se ejecuta igual.</li>
 * <li>B24: con mindicador.cl caído responde "no disponible" o el último valor guardado con
 * su fecha, nunca UF 36.500 / USD 980.</li>
 * </ul>
 */
@AutoConfigureMockMvc
@org.springframework.context.annotation.Import(PlataformaSinRedisIntegrationTest.CacheProbeConfig.class)
@TestPropertySource(properties = {
        "spring.data.redis.host=127.0.0.1",
        "spring.data.redis.port=6399",
        "spring.data.redis.connect-timeout=500ms",
        "spring.data.redis.timeout=500ms"
})
class PlataformaSinRedisIntegrationTest extends BaseIntegrationTest {

    private static final AtomicInteger IP = new AtomicInteger(1);

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private RedisConnectionFactory redisConnectionFactory;
    @Autowired private CountingService countingService;

    @MockitoBean private EconomicIndicatorsSource source;

    @TestConfiguration
    static class CacheProbeConfig {
        @Bean
        CountingService countingService() {
            return new CountingService();
        }
    }

    static class CountingService {
        final AtomicInteger calls = new AtomicInteger();

        @Cacheable("probe")
        public String value(String key) {
            calls.incrementAndGet();
            return "valor-" + key;
        }

        public int calls() {
            return calls.get();
        }
    }

    @Test
    void redisConfig_usaSpringDataRedis() {
        LettuceConnectionFactory lettuce = (LettuceConnectionFactory) redisConnectionFactory;
        assertEquals("127.0.0.1", lettuce.getHostName());
        assertEquals(6399, lettuce.getPort());
    }

    @Test
    void cacheableSinRedis_ejecutaElMetodoSinError() {
        assertEquals("valor-a", countingService.value("a"));
        assertEquals("valor-a", countingService.value("a"));
        assertEquals(2, countingService.calls(), "sin Redis no hay caché, pero tampoco error");
    }

    @Test
    void indicadoresSinRedisYSinFuente_noDisponibleLuegoUltimoConocido() throws Exception {
        when(source.name()).thenReturn("mindicador.cl");
        when(source.fetchToday()).thenThrow(new IntegrationException("mindicador.cl no respondió"));
        jdbc.update("DELETE FROM public.economic_indicator_values");
        String token = register();

        JsonNode first = indicators(token);
        assertEquals("NO_DISPONIBLE", first.get("status").asText());
        assertTrue(first.get("uf").isNull());
        assertTrue(first.get("usd").isNull());
        assertTrue(first.get("utm").isNull());

        jdbc.update("INSERT INTO public.economic_indicator_values (code, value_date, value, source, fetched_at)"
                + " VALUES ('uf', DATE '2026-12-04', 39646.13, 'mindicador.cl', now() - interval '3 days')");
        JsonNode second = indicators(token);
        assertEquals("ULTIMO_CONOCIDO", second.get("status").asText());
        assertEquals(0, second.get("uf").decimalValue().compareTo(new java.math.BigDecimal("39646.13")));
        assertEquals("2026-12-04", second.get("date").asText());
        assertTrue(second.get("usd").isNull(), "nunca USD 980 de respaldo");
    }

    private JsonNode indicators(String token) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/integration/indicators/today")
                .header("Authorization", "Bearer " + token)).andReturn();
        assertEquals(200, result.getResponse().getStatus(), result.getResponse().getContentAsString());
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private String register() throws Exception {
        String stamp = UUID.randomUUID().toString().substring(0, 8);
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                .header("X-Forwarded-For", "10.88.0." + IP.getAndIncrement())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("rut", rut(stamp), "razonSocial", "Redis " + stamp,
                        "adminEmail", "redis-" + stamp + "@example.com", "adminPassword", "Clave123!"))))
                .andReturn();
        assertEquals(200, result.getResponse().getStatus(), result.getResponse().getContentAsString());
        Cookie cookie = result.getResponse().getCookie("access_token");
        assertNotNull(cookie);
        return cookie.getValue();
    }

    static String rut(String stamp) {
        int body = 60_000_000 + Math.abs(stamp.hashCode() % 9_000_000);
        int sum = 0;
        int factor = 2;
        for (char c : new StringBuilder(String.valueOf(body)).reverse().toString().toCharArray()) {
            sum += (c - '0') * factor;
            factor = factor == 7 ? 2 : factor + 1;
        }
        int rest = 11 - (sum % 11);
        return body + "-" + (rest == 11 ? "0" : rest == 10 ? "K" : String.valueOf(rest));
    }
}
