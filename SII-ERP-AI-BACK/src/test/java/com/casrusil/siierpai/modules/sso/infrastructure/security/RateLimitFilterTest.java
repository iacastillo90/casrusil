package com.casrusil.siierpai.modules.sso.infrastructure.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * El límite de 10/min por IP aplica a login, registro e invitaciones (credenciales),
 * no a /auth/me, que el front llama en cada navegación.
 */
class RateLimitFilterTest {

    private final RateLimitFilter filter = new RateLimitFilter();

    @Test
    void login_seLimitaA10PorMinutoPorIp() throws Exception {
        for (int i = 1; i <= 10; i++) {
            assertEquals(200, call("POST", "/api/v1/auth/login"), "intento " + i);
        }
        assertEquals(429, call("POST", "/api/v1/auth/login"));
        assertEquals(429, call("POST", "/api/v1/auth/register"));
        assertEquals(429, call("POST", "/api/v1/auth/invitations/accept"));
    }

    @Test
    void authMe_noConsumeNiRecibeElLimite() throws Exception {
        for (int i = 1; i <= 50; i++) {
            assertEquals(200, call("GET", "/api/v1/auth/me"), "navegación " + i);
        }
        for (int i = 1; i <= 10; i++) {
            call("POST", "/api/v1/auth/login");
        }
        assertEquals(200, call("GET", "/api/v1/auth/me"), "/auth/me no debe quedar bloqueado tras 10 logins");
        assertEquals(200, call("POST", "/api/v1/auth/logout"));
    }

    private int call(String method, String uri) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        request.setRemoteAddr("203.0.113.7");
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response.getStatus();
    }
}
