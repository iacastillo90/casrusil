package com.casrusil.siierpai.modules.sso.infrastructure.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RateLimitFilterTest {

    private int call(RateLimitFilter filter, String remoteAddr, String forwardedFor) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/auth/login");
        request.setRemoteAddr(remoteAddr);
        if (forwardedFor != null) {
            request.addHeader("X-Forwarded-For", forwardedFor);
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response.getStatus();
    }

    @Test
    void cambiarXForwardedForNoEvitaElLimite() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(2);

        assertEquals(200, call(filter, "203.0.113.7", "1.1.1.1"));
        assertEquals(200, call(filter, "203.0.113.7", "2.2.2.2"));
        assertEquals(429, call(filter, "203.0.113.7", "3.3.3.3"));
        // Otra IP real sigue pudiendo entrar.
        assertEquals(200, call(filter, "198.51.100.9", null));
    }
}
