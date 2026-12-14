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
import com.casrusil.siierpai.shared.domain.exception.ConflictException;
import com.casrusil.siierpai.shared.domain.exception.ResourceNotFoundException;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.domain.valueobject.UserId;
import com.casrusil.siierpai.shared.infrastructure.context.UserContext;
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
 * <li>A41: una invitación no se repite. Si el email ya tiene una invitación vigente con
 * el mismo rol, responde 409 {@value #INVITATION_ALREADY_PENDING} y no envía otro correo
 * (para reenviarla, se anula y se invita de nuevo). Con otro rol, la nueva reemplaza a la
 * anterior: queda una sola vigente por email y empresa.</li>
 * <li>No se invita a quien ya es miembro activo de la empresa (409
 * {@value #INVITATION_ALREADY_MEMBER}).</li>
 * <li>A42: el invitador que se nombra en el correo es el usuario de la sesión
 * ({@code UserContext}, o el principal del JWT si el contexto no está enlazado).</li>
 * </ul>
 */
@Service
public class UserInvitationService implements InviteUserUseCase {

    /** El email ya tiene una invitación vigente con ese rol en la empresa. */
    public static final String INVITATION_ALREADY_PENDING = "INVITATION_ALREADY_PENDING";
    /** El email ya es miembro activo de la empresa. */
    public static final String INVITATION_ALREADY_MEMBER = "INVITATION_ALREADY_MEMBER";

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
            throw new ConflictException(INVITATION_ALREADY_MEMBER,
                    "Ese email ya es usuario activo de esta empresa.");
        }
        String inviter = inviterName();

        // Una sola invitación vigente por email y empresa. Con el mismo rol no se repite
        // (409); con otro rol, la nueva reemplaza a la anterior. Las vencidas se cierran.
        Instant now = Instant.now();
        String emailKey = normalizedEmail.toLowerCase(Locale.ROOT);
        for (UserInvitation pending : invitationRepository.findPendingByCompany(companyId)) {
            if (!pending.getEmail().toLowerCase(Locale.ROOT).equals(emailKey)) {
                continue;
            }
            if (pending.expireIfDue(now)) {
                invitationRepository.save(pending);
                continue;
            }
            if (parsedRole.name().equals(parseRoleOrNull(pending.getRole()))) {
                throw new ConflictException(INVITATION_ALREADY_PENDING,
                        "Ese email ya tiene una invitación vigente con el mismo rol. Para reenviarla, "
                                + "anúlala e invita de nuevo.");
            }
            pending.revoke();
            invitationRepository.save(pending);
        }

        UserInvitation invitation = UserInvitation.create(normalizedEmail, companyId, parsedRole.name());
        UserInvitation savedInvitation = invitationRepository.save(invitation);

        Company company = companyService.getCompany(companyId);
        String inviteLink = frontendUrl + "/register?token=" + savedInvitation.getToken();
        emailService.sendInvitationEmail(normalizedEmail, inviteLink, company, inviter);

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

    /**
     * A42: nombre del usuario de la sesión que invita. Sale de {@code UserContext} si está
     * enlazado (nombre directo o id); si no, del principal que deja el filtro JWT. Nunca
     * de la petición. Invitar exige una sesión: sin usuario no se envía nada.
     */
    String inviterName() {
        String contextName = UserContext.getUserName();
        if (contextName != null && !contextName.isBlank()) {
            return contextName;
        }
        UserId inviterId = UserContext.getUserId();
        if (inviterId == null) {
            var auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.getPrincipal() instanceof UserId principal) {
                inviterId = principal;
            }
        }
        if (inviterId == null) {
            throw new IllegalStateException("No hay un usuario autenticado para enviar la invitación.");
        }
        return userRepository.findById(inviterId)
                .map(u -> u.getFullName() != null && !u.getFullName().isBlank() ? u.getFullName() : u.getEmail())
                .orElseThrow(() -> new IllegalStateException("El usuario de la sesión no existe."));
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

    private static String parseRoleOrNull(String raw) {
        try {
            return parseRole(raw).name();
        } catch (IllegalArgumentException e) {
            return null;
        }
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
