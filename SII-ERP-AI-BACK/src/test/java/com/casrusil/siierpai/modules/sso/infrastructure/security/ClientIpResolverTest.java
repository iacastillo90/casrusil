package com.casrusil.siierpai.modules.sso.infrastructure.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * D10 (A-2): X-Forwarded-For no puede usarse para saltarse el límite de intentos de login.
 */
class ClientIpResolverTest {

    private final ClientIpResolver resolver = ClientIpResolver.withDefaults();

    @Test
    void clienteDirecto_ignoraXForwardedFor() {
        MockHttpServletRequest request = request("203.0.113.7", "198.51.100.1");
        assertEquals("203.0.113.7", resolver.resolve(request));
    }

    @Test
    void detrasDeProxyInterno_usaLaPrimeraIpNoConfiableDesdeLaDerecha() {
        // El atacante inventa "198.51.100.1"; el proxy agrega su IP real a la derecha.
        MockHttpServletRequest request = request("172.18.0.5", "198.51.100.1, 203.0.113.7");
        assertEquals("203.0.113.7", resolver.resolve(request));
    }

    @Test
    void ipsPrivadasInventadas_noOcultanLaIpReal() {
        MockHttpServletRequest request = request("10.0.0.2", "10.9.9.9, 203.0.113.7, 10.0.0.3");
        assertEquals("203.0.113.7", resolver.resolve(request));
    }

    @Test
    void cadenaSoloInterna_usaLaMasLejana() {
        // E2E local: Playwright desde loopback con IPs privadas por corrida.
        MockHttpServletRequest request = request("127.0.0.1", "10.77.0.4");
        assertEquals("10.77.0.4", resolver.resolve(request));
    }

    @Test
    void sinHeader_usaRemoteAddr() {
        assertEquals("127.0.0.1", resolver.resolve(request("127.0.0.1", null)));
    }

    @Test
    void rateLimitFilter_noSeSaltaCambiandoElHeader() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(resolver);
        for (int i = 1; i <= 10; i++) {
            assertEquals(200, login(filter, "203.0.113.7", "198.51.100." + i), "intento " + i);
        }
        assertEquals(429, login(filter, "203.0.113.7", "198.51.100.99"));
    }

    private static int login(RateLimitFilter filter, String remote, String forwarded) throws Exception {
        MockHttpServletRequest request = request(remote, forwarded);
        request.setMethod("POST");
        request.setRequestURI("/api/v1/auth/login");
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response.getStatus();
    }

    private static MockHttpServletRequest request(String remote, String forwarded) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/auth/login");
        request.setRemoteAddr(remote);
        if (forwarded != null) {
            request.addHeader("X-Forwarded-For", forwarded);
        }
        return request;
    }
}
