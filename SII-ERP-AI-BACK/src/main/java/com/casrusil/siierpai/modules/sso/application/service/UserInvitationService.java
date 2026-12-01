package com.casrusil.siierpai.modules.sso.application.service;

import com.casrusil.siierpai.modules.sso.domain.exception.InvitationNoLongerValidException;
import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.sso.domain.model.User;
import com.casrusil.siierpai.modules.sso.domain.model.UserInvitation;
import com.casrusil.siierpai.modules.sso.domain.model.UserRole;
import com.casrusil.siierpai.modules.sso.domain.port.in.InviteUserUseCase;
import com.casrusil.siierpai.modules.sso.domain.port.in.ManageCompanyUseCase;
import com.casrusil.siierpai.modules.sso.domain.port.in.ManageUserUseCase;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyMembershipRepository;
import com.casrusil.siierpai.modules.sso.domain.port.out.UserInvitationRepository;
import com.casrusil.siierpai.modules.sso.domain.port.out.UserRepository;
import com.casrusil.siierpai.shared.domain.exception.ResourceNotFoundException;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.domain.valueobject.UserId;
import com.casrusil.siierpai.shared.infrastructure.mail.EmailService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Invitaciones de usuarios a una empresa existente, con un rol (P6).
 *
 * <ul>
 * <li>El email puede no tener cuenta (al aceptar se crea con nombre y contraseña) o ya
 * tenerla en otra empresa (al aceptar se pide su contraseña actual y se agrega la
 * membresía a esa cuenta: el contador suma una empresa sin crear otro usuario).</li>
 * <li>Invitar de nuevo al mismo email anula la invitación pendiente anterior: queda una
 * sola vigente por email y empresa.</li>
 * <li>No se invita a quien ya es miembro activo de la empresa (409).</li>
 * </ul>
 */
@Service
public class UserInvitationService implements InviteUserUseCase {

    private final UserInvitationRepository invitationRepository;
    private final EmailService emailService;
    private final ManageCompanyUseCase companyService;
    private final UserRepository userRepository;
    private final ManageUserUseCase manageUserUseCase;
    private final CompanyMembershipRepository membershipRepository;
    private final CompanyMembershipService membershipService;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.frontend.url:http://localhost:3000}")
    private String frontendUrl;

    public UserInvitationService(UserInvitationRepository invitationRepository, EmailService emailService,
            ManageCompanyUseCase companyService, UserRepository userRepository,
            ManageUserUseCase manageUserUseCase, CompanyMembershipRepository membershipRepository,
            CompanyMembershipService membershipService, PasswordEncoder passwordEncoder) {
        this.invitationRepository = invitationRepository;
        this.emailService = emailService;
        this.companyService = companyService;
        this.userRepository = userRepository;
        this.manageUserUseCase = manageUserUseCase;
        this.membershipRepository = membershipRepository;
        this.membershipService = membershipService;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public UserInvitation inviteUser(String email, CompanyId companyId, String role) {
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("El email es obligatorio");
        }
        String normalizedEmail = email.trim();
        UserRole parsedRole = parseRole(role);

        Optional<User> existing = userRepository.findByEmail(normalizedEmail);
        if (existing.isPresent() && membershipRepository.findByUserIdAndCompanyId(existing.get().getId(), companyId)
                .filter(m -> m.isActive())
                .isPresent()) {
            throw new IllegalStateException("Ese email ya es usuario activo de esta empresa");
        }

        // Una sola invitación vigente por email y empresa: la nueva reemplaza a la anterior.
        for (UserInvitation pending : invitationRepository.findPendingByCompany(companyId)) {
            if (pending.getEmail().toLowerCase(Locale.ROOT).equals(normalizedEmail.toLowerCase(Locale.ROOT))) {
                pending.revoke();
                invitationRepository.save(pending);
            }
        }

        UserInvitation invitation = UserInvitation.create(normalizedEmail, companyId, parsedRole.name());
        UserInvitation savedInvitation = invitationRepository.save(invitation);

        Company company = companyService.getCompany(companyId);
        String inviteLink = frontendUrl + "/register?token=" + savedInvitation.getToken();
        emailService.sendInvitationEmail(normalizedEmail, inviteLink, company, inviterName());

        return savedInvitation;
    }

    @Override
    @Transactional(readOnly = true)
    public List<UserInvitation> pendingInvitations(CompanyId companyId) {
        Instant now = Instant.now();
        return invitationRepository.findPendingByCompany(companyId).stream()
                .filter(i -> now.isBefore(i.getExpiresAt()))
                .toList();
    }

    @Override
    @Transactional
    public void revokeInvitation(CompanyId companyId, UUID invitationId) {
        UserInvitation invitation = invitationRepository.findById(invitationId)
                .filter(i -> i.getTargetCompanyId().equals(companyId))
                .orElseThrow(() -> new ResourceNotFoundException("Invitación no encontrada"));
        invitation.revoke();
        invitationRepository.save(invitation);
    }

    @Override
    @Transactional(noRollbackFor = InvitationNoLongerValidException.class)
    public InvitationPreview previewInvitation(String token) {
        UserInvitation invitation = usableInvitation(token);
        String companyName = companyService.getCompany(invitation.getTargetCompanyId()).getRazonSocial();
        boolean existingAccount = userRepository.findByEmail(invitation.getEmail()).isPresent();
        return new InvitationPreview(invitation.getEmail(), invitation.getRole(), companyName,
                invitation.getExpiresAt(), existingAccount);
    }

    /**
     * Acepta la invitación en una sola transacción: la invitación queda ACCEPTED antes de
     * crear el usuario o la membresía, así un segundo intento con el mismo token falla (410)
     * y si algo falla se revierte todo.
     *
     * <p>Si el email ya tiene cuenta, {@code rawPassword} debe ser su contraseña actual (el
     * token prueba que controla el email; la contraseña, que es el dueño de la cuenta) y
     * {@code fullName} se ignora. Si no coincide responde "Credenciales inválidas" y la
     * invitación sigue pendiente.</p>
     */
    @Override
    @Transactional(noRollbackFor = InvitationNoLongerValidException.class)
    public AcceptedInvitation acceptInvitation(String token, String fullName, String rawPassword) {
        UserInvitation invitation = usableInvitation(token);
        UserRole role = parseRole(invitation.getRole());

        Optional<User> existing = userRepository.findByEmail(invitation.getEmail());
        if (existing.isPresent()) {
            User user = existing.get();
            if (!user.isActive() || rawPassword == null
                    || !passwordEncoder.matches(rawPassword, user.getPasswordHash())) {
                throw new AuthService.InvalidCredentialsException();
            }
            invitation.accept();
            invitationRepository.save(invitation);
            membershipService.grant(user.getId(), invitation.getTargetCompanyId(), role);
            return new AcceptedInvitation(user, role, true);
        }

        invitation.accept();
        invitationRepository.save(invitation);
        if (fullName == null || fullName.isBlank()) {
            throw new IllegalArgumentException("El nombre es obligatorio para crear la cuenta");
        }
        User created = manageUserUseCase.createUser(invitation.getEmail(), fullName, rawPassword, role,
                invitation.getTargetCompanyId());
        return new AcceptedInvitation(created, role, false);
    }

    private String inviterName() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof UserId userId) {
            return userRepository.findById(userId)
                    .map(u -> u.getFullName() != null ? u.getFullName() : u.getEmail())
                    .orElse("Un administrador");
        }
        return "Un administrador";
    }

    private UserInvitation usableInvitation(String token) {
        if (token == null || token.isBlank()) {
            throw new ResourceNotFoundException("Invitación no encontrada");
        }
        UserInvitation invitation = invitationRepository.findByToken(token)
                .orElseThrow(() -> new ResourceNotFoundException("Invitación no encontrada"));
        if (invitation.expireIfDue(Instant.now())) {
            invitationRepository.save(invitation);
        }
        if (invitation.getStatus() != UserInvitation.Status.PENDING) {
            throw new InvitationNoLongerValidException(
                    "La invitación ya fue usada o venció. Pide una nueva al administrador.");
        }
        return invitation;
    }

    private static UserRole parseRole(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (value.startsWith("ROLE_")) {
            value = value.substring("ROLE_".length());
        }
        try {
            return UserRole.valueOf(value);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Rol inválido: " + raw);
        }
    }
}
