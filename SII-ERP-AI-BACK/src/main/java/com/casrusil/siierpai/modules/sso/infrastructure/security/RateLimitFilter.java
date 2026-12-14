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

    /** D10: tope de IPs distintas en memoria antes de purgar las ventanas vencidas. */
    static final int MAX_TRACKED_CLIENTS = 10_000;

    private final ClientIpResolver clientIpResolver;

    public RateLimitFilter() {
        this(ClientIpResolver.withDefaults());
    }

    @org.springframework.beans.factory.annotation.Autowired
    public RateLimitFilter(
            @org.springframework.beans.factory.annotation.Value(ClientIpResolver.TRUSTED_PROXIES_PROPERTY)
            String trustedProxies) {
        this(new ClientIpResolver(trustedProxies));
    }

    RateLimitFilter(ClientIpResolver clientIpResolver) {
        this.clientIpResolver = clientIpResolver;
    }

    private static final int MAX_REQUESTS_PER_MINUTE = 10;
    private static final long WINDOW_TIME_MS = 60000; // 1 minuto

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        
        // Solo los endpoints que reciben credenciales o tokens (anti fuerza bruta).
        // GET /auth/me y /auth/logout quedan fuera: el front llama /auth/me en cada
        // navegación y con 10/min un usuario normal recibía 429 al abrir varias páginas.
        if (isCredentialEndpoint(request)) {
            String clientIp = clientIpResolver.resolve(request);
            evictExpiredIfNeeded();
            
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

            if (record.count > MAX_REQUESTS_PER_MINUTE) {
                response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
                response.setContentType("application/json;charset=UTF-8");
                // F35: mensaje en español y código estable.
                response.getWriter().write("{\"status\":429,\"error\":\"Too Many Requests\","
                        + "\"errorCode\":\"RATE_LIMITED\","
                        + "\"message\":\"Demasiados intentos seguidos. Espera un minuto y vuelve a intentarlo.\"}");
                return;
            }
        }

        filterChain.doFilter(request, response);
    }

    static boolean isCredentialEndpoint(HttpServletRequest request) {
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            return false;
        }
        String uri = request.getRequestURI();
        return uri.equals("/api/v1/auth/login") || uri.equals("/api/v1/auth/register")
                || uri.startsWith("/api/v1/auth/invitations/")
                || uri.equals("/auth/login") || uri.equals("/auth/register");
    }

    /** Evita que el mapa crezca sin límite: borra las ventanas ya vencidas. */
    private void evictExpiredIfNeeded() {
        if (requestCounts.size() < MAX_TRACKED_CLIENTS) {
            return;
        }
        long now = Instant.now().toEpochMilli();
        requestCounts.entrySet().removeIf(e -> (now - e.getValue().windowStart) > WINDOW_TIME_MS);
    }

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
