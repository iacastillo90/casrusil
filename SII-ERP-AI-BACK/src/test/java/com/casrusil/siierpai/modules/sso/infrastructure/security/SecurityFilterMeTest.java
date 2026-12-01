package com.casrusil.siierpai.modules.sso.infrastructure.security;

import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.domain.valueobject.UserId;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SecurityFilterMeTest {

    private final JwtTokenProvider jwtTokenProvider = mock(JwtTokenProvider.class);
    private final TokenBlacklistService tokenBlacklistService = mock(TokenBlacklistService.class);
    private final com.casrusil.siierpai.modules.sso.domain.port.out.CompanyMembershipRepository membershipRepository =
            mock(com.casrusil.siierpai.modules.sso.domain.port.out.CompanyMembershipRepository.class);
    private final SecurityFilter filter = new SecurityFilter(jwtTokenProvider, tokenBlacklistService,
            membershipRepository);

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void me_isNotPublicAndSetsAuthenticationFromJwt() throws Exception {
        UserId userId = UserId.generate();
        CompanyId companyId = CompanyId.random();
        Claims claims = mock(Claims.class);
        when(claims.get("role", String.class)).thenReturn("ADMIN");
        when(jwtTokenProvider.validateToken("token")).thenReturn(true);
        when(jwtTokenProvider.getClaims("token")).thenReturn(claims);
        when(jwtTokenProvider.getCompanyIdFromToken("token")).thenReturn(companyId);
        when(jwtTokenProvider.getUserIdFromToken("token")).thenReturn(userId);
        when(tokenBlacklistService.isBlacklisted("token")).thenReturn(false);
        when(membershipRepository.findEffectiveRole(userId, companyId))
                .thenReturn(java.util.Optional.of(com.casrusil.siierpai.modules.sso.domain.model.UserRole.ADMIN));

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/auth/me");
        request.addHeader("Authorization", "Bearer token");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chainInvoked = new AtomicBoolean(false);

        filter.doFilter(request, response, (req, res) -> chainInvoked.set(true));

        assertTrue(chainInvoked.get());
        assertNotNull(SecurityContextHolder.getContext().getAuthentication());
        assertEquals(userId, SecurityContextHolder.getContext().getAuthentication().getPrincipal());
        assertTrue(SecurityContextHolder.getContext().getAuthentication().getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_ADMIN")));
    }

    /** P6: el rol sale de la membresía vigente, no del JWT. */
    @Test
    void rolDeLaMembresiaVigente_noElDelToken() throws Exception {
        UserId userId = UserId.generate();
        CompanyId companyId = CompanyId.random();
        stubToken(userId, companyId);
        when(membershipRepository.findEffectiveRole(userId, companyId))
                .thenReturn(java.util.Optional.of(com.casrusil.siierpai.modules.sso.domain.model.UserRole.AUDITOR));

        filter.doFilter(request(), new MockHttpServletResponse(), (req, res) -> { });

        assertTrue(SecurityContextHolder.getContext().getAuthentication().getAuthorities().stream()
                .allMatch(authority -> authority.getAuthority().equals("ROLE_AUDITOR")));
    }

    /** P6: quitado de la empresa, el token ya emitido deja de autenticar al instante. */
    @Test
    void sinMembresiaVigente_elTokenNoAutentica() throws Exception {
        UserId userId = UserId.generate();
        CompanyId companyId = CompanyId.random();
        stubToken(userId, companyId);
        when(membershipRepository.findEffectiveRole(userId, companyId)).thenReturn(java.util.Optional.empty());
        java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();

        filter.doFilter(request(), new MockHttpServletResponse(), (req, res) -> calls.incrementAndGet());

        assertEquals(1, calls.get(), "la cadena sigue una sola vez, sin autenticación");
        assertEquals(null, SecurityContextHolder.getContext().getAuthentication());
    }

    private void stubToken(UserId userId, CompanyId companyId) {
        Claims claims = mock(Claims.class);
        when(claims.get("role", String.class)).thenReturn("ADMIN");
        when(jwtTokenProvider.validateToken("token")).thenReturn(true);
        when(jwtTokenProvider.getClaims("token")).thenReturn(claims);
        when(jwtTokenProvider.getCompanyIdFromToken("token")).thenReturn(companyId);
        when(jwtTokenProvider.getUserIdFromToken("token")).thenReturn(userId);
        when(tokenBlacklistService.isBlacklisted("token")).thenReturn(false);
    }

    private static MockHttpServletRequest request() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/invoices");
        request.addHeader("Authorization", "Bearer token");
        return request;
    }

    @Test
    void loginRemainsPublicAndDoesNotSetAuthentication() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/auth/login");
        request.addHeader("Authorization", "Bearer token");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chainInvoked = new AtomicBoolean(false);

        filter.doFilter(request, response, (req, res) -> chainInvoked.set(true));

        assertTrue(chainInvoked.get());
        assertEquals(null, SecurityContextHolder.getContext().getAuthentication());
        verify(jwtTokenProvider, never()).validateToken("token");
    }
}
