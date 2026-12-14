package com.casrusil.siierpai.modules.sso.infrastructure.web;

import com.casrusil.siierpai.modules.sso.application.service.AuthService;
import com.casrusil.siierpai.modules.sso.application.service.CompanyMembershipService;
import com.casrusil.siierpai.modules.sso.application.service.CompanyMembershipService.ActiveMembership;
import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.sso.domain.model.CompanyMembership;
import com.casrusil.siierpai.modules.sso.domain.model.User;
import com.casrusil.siierpai.modules.sso.domain.model.UserRole;
import com.casrusil.siierpai.modules.sso.domain.port.out.UserRepository;
import com.casrusil.siierpai.modules.sso.infrastructure.security.JwtTokenProvider;
import com.casrusil.siierpai.modules.sso.infrastructure.security.LoginRateLimiter;
import com.casrusil.siierpai.modules.sso.infrastructure.security.TokenBlacklistService;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.domain.valueobject.UserId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthMeControllerTest {

    private final UserRepository userRepository = mock(UserRepository.class);
    private final CompanyMembershipService membershipService = mock(CompanyMembershipService.class);
    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new AuthController(
            mock(AuthService.class),
            mock(LoginRateLimiter.class),
            mock(TokenBlacklistService.class),
            mock(JwtTokenProvider.class),
            userRepository,
            membershipService,
            com.casrusil.siierpai.modules.sso.infrastructure.security.ClientIpResolver.DEFAULT_TRUSTED_PROXIES)).build();

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void me_returnsAuthenticatedUserWithoutSensitiveData() throws Exception {
        Company company = Company.create("76123456-7", "Empresa QA SpA", "qa@example.com");
        UserId userId = UserId.generate();
        User user = user(userId, company.getId(), true);
        CompanyMembership membership = CompanyMembership.create(userId, company.getId(), UserRole.ACCOUNTANT);

        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(membershipService.activeMemberships(userId))
                .thenReturn(List.of(new ActiveMembership(membership, company)));
        authenticate(userId, "ROLE_ACCOUNTANT");

        meAs(company.getId())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(userId.getValue().toString()))
                .andExpect(jsonPath("$.email").value("usuario@example.com"))
                .andExpect(jsonPath("$.name").value("Usuario QA"))
                .andExpect(jsonPath("$.role").value("ACCOUNTANT"))
                .andExpect(jsonPath("$.companyId").value(company.getId().getValue().toString()))
                .andExpect(jsonPath("$.companies[0].id").value(company.getId().getValue().toString()))
                .andExpect(jsonPath("$.companies[0].name").value("Empresa QA SpA"))
                .andExpect(jsonPath("$.companies[0].rut").value("76123456-7"))
                .andExpect(jsonPath("$.companies[0].role").value("ACCOUNTANT"))
                .andExpect(jsonPath("$.companies[0].membershipId").value(membership.getId().toString()))
                .andExpect(jsonPath("$.companies[0].current").value(true))
                .andExpect(jsonPath("$.token").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.password").doesNotExist());
    }

    @Test
    void me_rolEsElDeLaEmpresaActivaYListaTodasSusEmpresas() throws Exception {
        Company a = Company.create("76111111-1", "Cliente A SpA", "a@example.com");
        Company b = Company.create("76222222-2", "Cliente B SpA", "b@example.com");
        UserId userId = UserId.generate();
        when(userRepository.findById(userId)).thenReturn(Optional.of(user(userId, a.getId(), true)));
        when(membershipService.activeMemberships(userId)).thenReturn(List.of(
                new ActiveMembership(CompanyMembership.create(userId, a.getId(), UserRole.ADMIN), a),
                new ActiveMembership(CompanyMembership.create(userId, b.getId(), UserRole.AUDITOR), b)));
        authenticate(userId, "ROLE_AUDITOR");

        meAs(b.getId())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("AUDITOR"))
                .andExpect(jsonPath("$.companyId").value(b.getId().getValue().toString()))
                .andExpect(jsonPath("$.companies.length()").value(2))
                .andExpect(jsonPath("$.companies[0].current").value(false))
                .andExpect(jsonPath("$.companies[1].current").value(true));
    }

    @Test
    void me_sinMembresiaEnLaEmpresaDelTokenEs401() throws Exception {
        Company a = Company.create("76333333-3", "Propia SpA", "p@example.com");
        UserId userId = UserId.generate();
        when(userRepository.findById(userId)).thenReturn(Optional.of(user(userId, a.getId(), true)));
        when(membershipService.activeMemberships(userId)).thenReturn(List.of(
                new ActiveMembership(CompanyMembership.create(userId, a.getId(), UserRole.ADMIN), a)));
        authenticate(userId, "ROLE_ADMIN");

        meAs(CompanyId.random()).andExpect(status().isUnauthorized());
    }

    @Test
    void me_returnsUnauthorizedWithoutSession() throws Exception {
        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void me_returnsUnauthorizedWhenUserIsInactive() throws Exception {
        Company company = Company.create("76543210-K", "Empresa Inactiva SpA", "inactiva@example.com");
        UserId userId = UserId.generate();
        when(userRepository.findById(userId)).thenReturn(Optional.of(user(userId, company.getId(), false)));
        authenticate(userId, "ROLE_USER");

        meAs(company.getId()).andExpect(status().isUnauthorized());
    }

    private ResultActions meAs(CompanyId companyId) throws Exception {
        return ScopedValue.where(CompanyContext.COMPANY_ID, companyId)
                .call(() -> mockMvc.perform(get("/api/v1/auth/me")));
    }

    private static User user(UserId userId, CompanyId companyId, boolean active) {
        return new User(userId, "usuario@example.com", "Usuario QA", "hash-secreto-no-exponer",
                UserRole.ACCOUNTANT, companyId, active, Instant.now(), Map.of());
    }

    private static void authenticate(UserId userId, String authority) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(userId, null, List.of(new SimpleGrantedAuthority(authority))));
    }
}
