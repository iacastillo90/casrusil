package com.casrusil.siierpai.modules.sso.application.service;

import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.sso.domain.model.CompanyMembership;
import com.casrusil.siierpai.modules.sso.domain.model.User;
import com.casrusil.siierpai.modules.sso.domain.model.UserRole;
import com.casrusil.siierpai.modules.sso.domain.port.in.ManageCompanyUseCase;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyMembershipRepository;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import com.casrusil.siierpai.modules.sso.domain.port.out.UserRepository;
import com.casrusil.siierpai.shared.domain.exception.ResourceNotFoundException;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.domain.valueobject.UserId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Membresías usuario-empresa con rol por empresa (P6).
 *
 * <p>Responde "a qué empresas puede entrar este usuario y con qué rol". Una empresa es
 * utilizable solo si la membresía está activa, el usuario está activo y la empresa está
 * activa. La empresa activa de la sesión viaja en el JWT; este servicio decide si un JWT
 * nuevo para otra empresa se puede emitir (login y cambio de empresa) y si el JWT actual
 * sigue correspondiendo a una membresía válida ({@code /auth/me}).</p>
 */
@Service
public class CompanyMembershipService {

    /** Una membresía utilizable junto con su empresa. */
    public record ActiveMembership(CompanyMembership membership, Company company) {
    }

    private final CompanyMembershipRepository membershipRepository;
    private final CompanyRepository companyRepository;
    private final UserRepository userRepository;
    private final ManageCompanyUseCase companyManagementService;

    public CompanyMembershipService(CompanyMembershipRepository membershipRepository,
            CompanyRepository companyRepository, UserRepository userRepository,
            ManageCompanyUseCase companyManagementService) {
        this.membershipRepository = membershipRepository;
        this.companyRepository = companyRepository;
        this.userRepository = userRepository;
        this.companyManagementService = companyManagementService;
    }

    /** Membresías activas del usuario cuya empresa existe y está activa, las más antiguas primero. */
    @Transactional(readOnly = true)
    public List<ActiveMembership> activeMemberships(UserId userId) {
        List<ActiveMembership> result = new ArrayList<>();
        for (CompanyMembership membership : membershipRepository.findByUserId(userId)) {
            if (!membership.isActive()) {
                continue;
            }
            companyRepository.findById(membership.getCompanyId())
                    .filter(Company::isActive)
                    .ifPresent(company -> result.add(new ActiveMembership(membership, company)));
        }
        return result;
    }

    /**
     * Membresía con la que se inicia sesión: la de la empresa por defecto del usuario si está
     * utilizable; si no, la más antigua utilizable.
     */
    @Transactional(readOnly = true)
    public Optional<ActiveMembership> defaultMembership(User user) {
        List<ActiveMembership> active = activeMemberships(user.getId());
        return active.stream()
                .filter(a -> a.company().getId().equals(user.getCompanyId()))
                .findFirst()
                .or(() -> active.stream().findFirst());
    }

    /** La membresía utilizable del usuario en esa empresa, si existe. */
    @Transactional(readOnly = true)
    public Optional<ActiveMembership> activeMembership(UserId userId, CompanyId companyId) {
        return activeMemberships(userId).stream()
                .filter(a -> a.company().getId().equals(companyId))
                .findFirst();
    }

    /**
     * Resuelve una membresía del propio usuario por su id, para cambiar de empresa. Una
     * membresía ajena, inactiva o de una empresa inactiva responde 404 (no se revela si
     * existe).
     */
    @Transactional(readOnly = true)
    public ActiveMembership requireOwnActiveMembership(UserId userId, UUID membershipId) {
        return activeMemberships(userId).stream()
                .filter(a -> a.membership().getId().equals(membershipId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Empresa no encontrada entre tus empresas"));
    }

    /**
     * Crea una empresa nueva y deja al usuario como ADMIN de ella (un contador que suma un
     * cliente). La empresa queda con el email del usuario como contacto inicial y publica el
     * mismo evento de alta que el registro (siembra del plan de cuentas, etc.).
     */
    @Transactional
    public ActiveMembership createCompanyFor(UserId userId, String rut, String razonSocial) {
        User user = userRepository.findById(userId)
                .filter(User::isActive)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario no encontrado"));
        Company company = companyManagementService.registerCompany(rut, razonSocial, user.getEmail());
        CompanyMembership membership = membershipRepository.save(
                CompanyMembership.create(user.getId(), company.getId(), UserRole.ADMIN));
        return new ActiveMembership(membership, company);
    }

    /**
     * Agrega (o reactiva con el rol indicado) la membresía de un usuario existente en una
     * empresa. Lo usa la aceptación de invitaciones.
     */
    @Transactional
    public CompanyMembership grant(UserId userId, CompanyId companyId, UserRole role) {
        CompanyMembership membership = membershipRepository.findByUserIdAndCompanyId(userId, companyId)
                .orElseGet(() -> CompanyMembership.create(userId, companyId, role));
        membership.changeRole(role);
        membership.activate();
        return membershipRepository.save(membership);
    }

    @Transactional(readOnly = true)
    public Optional<CompanyMembership> membership(UserId userId, CompanyId companyId) {
        return membershipRepository.findByUserIdAndCompanyId(userId, companyId);
    }

    @Transactional(readOnly = true)
    public List<CompanyMembership> membersOf(CompanyId companyId) {
        return membershipRepository.findByCompanyId(companyId);
    }

    @Transactional
    public CompanyMembership save(CompanyMembership membership) {
        return membershipRepository.save(membership);
    }
}
