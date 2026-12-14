package com.casrusil.siierpai.modules.sso.infrastructure.security;

import jakarta.servlet.http.HttpServletRequest;

import java.util.regex.Pattern;

/**
 * Resuelve la IP del cliente para el rate limiting de login, registro e invitaciones.
 *
 * <p>D10 (A-2): antes se tomaba el primer valor de {@code X-Forwarded-For} tal cual, así que
 * cualquiera podía saltarse el límite cambiando ese header en cada intento. Ahora el header
 * solo se considera si la conexión viene de un proxy de confianza, y se recorre de derecha a
 * izquierda: la IP del cliente es la primera que no es de confianza. Es la misma regla que
 * usa {@code RemoteIpValve} de Tomcat.</p>
 *
 * <p>No es un bean: lo crean {@link RateLimitFilter} y {@code AuthController} con la
 * propiedad, para no obligar a registrarlo en los tests {@code @WebMvcTest}.</p>
 *
 * <p>Por omisión son de confianza loopback y las redes privadas (Docker, red interna del
 * balanceador). Se puede cambiar con {@code security.trusted-proxies} (expresión regular).</p>
 */
public class ClientIpResolver {

    /** Loopback IPv4/IPv6 y redes privadas RFC 1918, igual que el valor por omisión de Tomcat. */
    public static final String DEFAULT_TRUSTED_PROXIES =
            "127\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}"
            + "|10\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}"
            + "|192\\.168\\.\\d{1,3}\\.\\d{1,3}"
            + "|172\\.(1[6-9]|2[0-9]|3[0-1])\\.\\d{1,3}\\.\\d{1,3}"
            + "|0:0:0:0:0:0:0:1|::1";

    private final Pattern trustedProxies;

    /** Propiedad con la expresión regular de proxies de confianza. */
    public static final String TRUSTED_PROXIES_PROPERTY =
            "${security.trusted-proxies:" + DEFAULT_TRUSTED_PROXIES + "}";

    public ClientIpResolver(String trustedProxies) {
        this.trustedProxies = Pattern.compile(trustedProxies);
    }

    public static ClientIpResolver withDefaults() {
        return new ClientIpResolver(DEFAULT_TRUSTED_PROXIES);
    }

    public String resolve(HttpServletRequest request) {
        String remote = request.getRemoteAddr();
        if (!isTrusted(remote)) {
            return remote;
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded == null || forwarded.isBlank()) {
            return remote;
        }
        String[] hops = forwarded.split(",");
        String candidate = remote;
        for (int i = hops.length - 1; i >= 0; i--) {
            String hop = hops[i].trim();
            if (hop.isEmpty()) {
                continue;
            }
            candidate = hop;
            if (!isTrusted(hop)) {
                return hop;
            }
        }
        // Toda la cadena es interna (por ejemplo E2E local): la más lejana identifica al cliente.
        return candidate;
    }

    private boolean isTrusted(String ip) {
        return ip != null && trustedProxies.matcher(ip).matches();
    }
}
