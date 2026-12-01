package com.casrusil.siierpai.modules.sso.application.service;

import com.casrusil.siierpai.modules.sso.domain.model.CompanyMembership;
import com.casrusil.siierpai.modules.sso.domain.model.User;
import com.casrusil.siierpai.modules.sso.domain.model.UserRole;
import com.casrusil.siierpai.modules.sso.domain.port.in.ManageCompanyUseCase;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyMembershipRepository;
import com.casrusil.siierpai.modules.sso.domain.port.out.UserRepository;
import com.casrusil.siierpai.shared.domain.exception.DomainException;
import com.casrusil.siierpai.shared.domain.exception.ResourceNotFoundException;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.domain.valueobject.UserId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * P6: desactivar a un usuario quita su membresía en la empresa activa, no su cuenta ni
 * sus otras empresas.
 */
class SsoUserManagementServiceDeactivateTest {

    private final UserRepository userRepository = mock(UserRepository.class);
    private final CompanyMembershipRepository membershipRepository = mock(CompanyMembershipRepository.class);
    private final SsoUserManagementService service = new SsoUserManagementService(
            userRepository,
            mock(PasswordEncoder.class),
            mock(com.casrusil.siierpai.shared.infrastructure.mail.EmailService.class),
            mock(ManageCompanyUseCase.class),
            membershipRepository);

    @Test
    void desactivaSoloLaMembresiaEnLaEmpresaActiva() {
        CompanyId companyA = CompanyId.random();
        UserId targetId = UserId.generate();
        User user = user(targetId, companyA);
        CompanyMembership inA = CompanyMembership.create(targetId, companyA, UserRole.USER);

        when(userRepository.findById(targetId)).thenReturn(Optional.of(user));
        when(membershipRepository.findByUserIdAndCompanyId(targetId, companyA)).thenReturn(Optional.of(inA));

        CompanyContext.runInCompanyContext(companyA, () -> service.deactivateUser(targetId, UserId.generate()));

        assertFalse(inA.isActive());
        assertTrue(user.isActive(), "la cuenta sigue activa para sus otras empresas");
        verify(membershipRepository).save(inA);
        verify(userRepository, never()).save(any());
    }

    @Test
    void usuarioSinMembresiaEnLaEmpresaActivaEs404() {
        CompanyId companyA = CompanyId.random();
        UserId targetId = UserId.generate();
        when(userRepository.findById(targetId)).thenReturn(Optional.of(user(targetId, CompanyId.random())));
        when(membershipRepository.findByUserIdAndCompanyId(targetId, companyA)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> CompanyContext.runInCompanyContext(companyA,
                () -> service.deactivateUser(targetId, UserId.generate())));
    }

    @Test
    void noDejaALaEmpresaSinAdministrador() {
        CompanyId companyA = CompanyId.random();
        UserId targetId = UserId.generate();
        CompanyMembership onlyAdmin = CompanyMembership.create(targetId, companyA, UserRole.ADMIN);
        when(userRepository.findById(targetId)).thenReturn(Optional.of(user(targetId, companyA)));
        when(membershipRepository.findByUserIdAndCompanyId(targetId, companyA)).thenReturn(Optional.of(onlyAdmin));
        when(membershipRepository.findByCompanyId(companyA)).thenReturn(List.of(onlyAdmin));

        assertThrows(IllegalStateException.class, () -> CompanyContext.runInCompanyContext(companyA,
                () -> service.deactivateUser(targetId, UserId.generate())));
        assertTrue(onlyAdmin.isActive());
    }

    @Test
    void doesNotAllowSelfDeactivation() {
        UserId userId = UserId.generate();

        assertThrows(DomainException.class,
                () -> service.deactivateUser(userId, userId));

        verify(membershipRepository, never()).save(any());
    }

    private static User user(UserId id, CompanyId home) {
        return new User(id, "target@example.com", "Target", "hash", UserRole.USER, home, true, Instant.now(),
                Map.of());
    }
}
