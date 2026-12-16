package com.casrusil.siierpai.modules.sso.infrastructure.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Filtro de Rate Limiting para proteger endpoints de autenticación contra fuerza bruta.
 * Implementa un algoritmo simple tipo Token Bucket en memoria (o Map de contadores).
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    // Guarda IP -> [Intentos, Timestamp del primer intento en la ventana]
    private final Map<String, RateLimitRecord> requestCounts = new ConcurrentHashMap<>();

    private static final long WINDOW_TIME_MS = 60000; // 1 minuto
    /** Por sobre este tamaño se descartan las ventanas vencidas (evita crecer sin límite). */
    static final int MAX_TRACKED_CLIENTS = 10_000;

    private final int maxRequestsPerMinute;

    public RateLimitFilter(
            @org.springframework.beans.factory.annotation.Value("${security.auth.max-requests-per-minute:10}") int maxRequestsPerMinute) {
        this.maxRequestsPerMinute = maxRequestsPerMinute;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        
        // Solo aplicar rate limiting a endpoints de login/auth
        if (request.getRequestURI().startsWith("/api/v1/auth/")) {
            String clientIp = request.getRemoteAddr();
            if (requestCounts.size() > MAX_TRACKED_CLIENTS) {
                long now = Instant.now().toEpochMilli();
                requestCounts.values().removeIf(r -> (now - r.windowStart) > WINDOW_TIME_MS);
            }
            
            RateLimitRecord record = requestCounts.compute(clientIp, (key, value) -> {
                long now = Instant.now().toEpochMilli();
                if (value == null || (now - value.windowStart) > WINDOW_TIME_MS) {
                    // Nuevo registro o ventana expirada
                    return new RateLimitRecord(1, now);
                } else {
                    // Incrementar en la ventana actual
                    value.count++;
                    return value;
                }
            });

            if (record.count > maxRequestsPerMinute) {
                response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
                response.setContentType("application/json");
                response.getWriter().write("{\"error\": \"Too many requests. Please try again later.\"}");
                return;
            }
        }

        filterChain.doFilter(request, response);
    }

    // La IP es la de la conexión (getRemoteAddr). Antes se tomaba el primer valor de
    // X-Forwarded-For, que el cliente escribe a gusto: cambiándolo en cada intento se
    // evitaba el límite. Detrás de un proxy, server.forward-headers-strategy=native
    // hace que Tomcat corrija getRemoteAddr solo si el proxy es de la red interna.

    int trackedClients() {
        return requestCounts.size();
    }

    private static class RateLimitRecord {
        int count;
        long windowStart;

        RateLimitRecord(int count, long windowStart) {
            this.count = count;
            this.windowStart = windowStart;
        }
    }
}
