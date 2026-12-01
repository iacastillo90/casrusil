package com.casrusil.siierpai.modules.sso.application.service;

import com.casrusil.siierpai.modules.sso.domain.model.CompanyMembership;
import com.casrusil.siierpai.modules.sso.domain.model.User;
import com.casrusil.siierpai.modules.sso.domain.model.UserRole;
import com.casrusil.siierpai.modules.sso.domain.port.in.ManageUserUseCase;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyMembershipRepository;
import com.casrusil.siierpai.modules.sso.domain.port.out.UserRepository;
import com.casrusil.siierpai.shared.domain.exception.DomainException;
import com.casrusil.siierpai.shared.domain.exception.ResourceNotFoundException;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.domain.valueobject.UserId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Gestión de los usuarios de una empresa (P6: por membresía).
 *
 * <p>Un usuario puede pertenecer a varias empresas con un rol distinto en cada una. Todas
 * las operaciones de un administrador actúan sobre la membresía del usuario en la empresa
 * activa (la del JWT): cambiar el rol o desactivar a alguien en la empresa A no toca su
 * acceso a la empresa B. Un usuario sin membresía en la empresa activa se trata como
 * inexistente (404), sin revelar que existe en otra empresa.</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SsoUserManagementService implements ManageUserUseCase {

    /** Usuario con su membresía en una empresa (rol y estado en ESA empresa). */
    public record CompanyMember(User user, CompanyMembership membership) {
    }

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final com.casrusil.siierpai.shared.infrastructure.mail.EmailService emailService;
    private final com.casrusil.siierpai.modules.sso.domain.port.in.ManageCompanyUseCase companyService;
    private final CompanyMembershipRepository membershipRepository;

    /**
     * Crea un usuario nuevo con membresía en la empresa. Si el email ya tiene cuenta no se
     * crea otra (el email es único): si ya es miembro de esta empresa responde 409, y si es
     * de otra empresa también 409, indicando que se le invite.
     */
    @Override
    @Transactional
    public User createUser(String email, String fullName, String rawPassword, UserRole role, CompanyId companyId) {
        requireSameCompanyAsContext(companyId);
        var existing = userRepository.findByEmail(email);
        if (existing.isPresent()) {
            boolean alreadyMember = membershipRepository
                    .findByUserIdAndCompanyId(existing.get().getId(), companyId)
                    .isPresent();
            throw new IllegalStateException(alreadyMember
                    ? "Ese email ya es usuario de esta empresa"
                    : "Ese email ya tiene una cuenta. Invítalo a la empresa en vez de crearlo.");
        }
        String passwordHash = passwordEncoder.encode(rawPassword);
        User user = User.create(email, fullName, passwordHash, role, companyId);
        // UserRepository.save crea la membresía en la empresa con ese rol.
        User savedUser = userRepository.save(user);

        String companyName = companyService.getCompany(companyId).getRazonSocial();
        emailService.sendWelcomeEmail(email, fullName != null ? fullName : email, companyName);

        return savedUser;
    }

    /**
     * Cambia el rol del usuario en la empresa activa (su membresía). No permite dejar a la
     * empresa sin ningún ADMIN activo.
     */
    @Override
    @Transactional
    public User updateUser(UserId id, String email, UserRole role) {
        return changeRole(id, role).user();
    }

    /** Cambia el rol en la empresa activa y devuelve el usuario con su membresía actualizada. */
    @Transactional
    public CompanyMember changeRole(UserId id, UserRole role) {
        if (role == null) {
            throw new IllegalArgumentException("El rol es obligatorio");
        }
        CompanyMember member = requireMemberOfCurrentCompany(id);
        CompanyMembership membership = member.membership();
        if (membership.getRole() == UserRole.ADMIN && role != UserRole.ADMIN && membership.isActive()) {
            requireAnotherActiveAdmin(membership);
        }
        membership.changeRole(role);
        membershipRepository.save(membership);

        // Compatibilidad: users.role refleja el rol en la empresa por defecto del usuario.
        User user = member.user();
        if (user.getCompanyId().equals(membership.getCompanyId())) {
            user.updateRole(role);
            user = userRepository.save(user);
        }
        return new CompanyMember(user, membership);
    }

    @Override
    @Transactional
    public void changePassword(UserId id, String oldPassword, String newPassword) {
        User user = requireMemberOfCurrentCompany(id).user();

        if (!passwordEncoder.matches(oldPassword, user.getPasswordHash())) {
            throw new DomainException("Invalid old password") {
            };
        }

        user.changePassword(passwordEncoder.encode(newPassword));
        userRepository.save(user);
    }

    @Override
    public List<User> getUsersByCompany(CompanyId companyId) {
        requireSameCompanyAsContext(companyId);
        return getMembers(companyId).stream().map(CompanyMember::user).toList();
    }

    /** Usuarios de la empresa con su rol y estado en ella. */
    @Transactional(readOnly = true)
    public List<CompanyMember> getMembers(CompanyId companyId) {
        requireSameCompanyAsContext(companyId);
        List<CompanyMembership> memberships = membershipRepository.findByCompanyId(companyId);
        Map<UserId, User> users = userRepository.findAllByCompanyId(companyId).stream()
                .collect(Collectors.toMap(User::getId, Function.identity(), (a, b) -> a));
        return memberships.stream()
                .filter(m -> users.containsKey(m.getUserId()))
                .map(m -> new CompanyMember(users.get(m.getUserId()), m))
                .toList();
    }

    /**
     * Quita el acceso del usuario a la empresa activa (desactiva su membresía). No toca su
     * cuenta ni sus otras empresas. No permite que un administrador se quite a sí mismo.
     *
     * @param id          usuario a desactivar en la empresa activa
     * @param requesterId usuario autenticado que ejecuta la acción
     * @return el usuario (su cuenta sigue activa si tiene otras empresas)
     */
    @Transactional
    public User deactivateUser(UserId id, UserId requesterId) {
        if (id.equals(requesterId)) {
            throw new DomainException("No puedes desactivar tu propio usuario") {
            };
        }

        CompanyMember member = requireMemberOfCurrentCompany(id);
        CompanyMembership membership = member.membership();
        if (membership.getRole() == UserRole.ADMIN && membership.isActive()) {
            requireAnotherActiveAdmin(membership);
        }
        membership.deactivate();
        membershipRepository.save(membership);
        return member.user();
    }

    /**
     * Usuario y su membresía en la empresa activa. Sin empresa en el contexto (procesos
     * internos sin sesión) se usa la empresa por defecto del usuario.
     */
    private CompanyMember requireMemberOfCurrentCompany(UserId id) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        CompanyId current = CompanyContext.getCompanyId();
        CompanyId target = current != null ? current : user.getCompanyId();
        CompanyMembership membership = membershipRepository.findByUserIdAndCompanyId(id, target)
                // Un usuario de otra empresa se trata como inexistente (404), sin revelar el id.
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        return new CompanyMember(user, membership);
    }

    private void requireAnotherActiveAdmin(CompanyMembership membership) {
        boolean anotherAdmin = membershipRepository.findByCompanyId(membership.getCompanyId()).stream()
                .anyMatch(m -> !m.getId().equals(membership.getId())
                        && m.isActive()
                        && m.getRole() == UserRole.ADMIN);
        if (!anotherAdmin) {
            throw new IllegalStateException("La empresa debe tener al menos un administrador activo");
        }
    }

    private static void requireSameCompanyAsContext(CompanyId targetCompanyId) {
        CompanyId currentCompanyId = CompanyContext.getCompanyId();
        if (currentCompanyId != null && !currentCompanyId.equals(targetCompanyId)) {
            throw new ResourceNotFoundException("User not found");
        }
    }
}
