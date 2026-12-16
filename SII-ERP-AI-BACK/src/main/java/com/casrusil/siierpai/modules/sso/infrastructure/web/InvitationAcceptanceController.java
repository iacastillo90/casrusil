package com.casrusil.siierpai.modules.sso.infrastructure.web;

import com.casrusil.siierpai.modules.sso.application.service.SsoUserManagementService;
import com.casrusil.siierpai.modules.sso.domain.model.User;
import com.casrusil.siierpai.modules.sso.domain.model.UserInvitation;
import com.casrusil.siierpai.modules.sso.domain.model.UserRole;
import com.casrusil.siierpai.modules.sso.domain.port.in.InviteUserUseCase;
import com.casrusil.siierpai.modules.sso.domain.port.in.ManageCompanyUseCase;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;

/**
 * Aceptación de invitaciones por la persona invitada, que todavía no tiene cuenta.
 *
 * <p>Vive bajo {@code /api/v1/auth} porque es público: antes estaba en
 * {@code /api/v1/sso/users}, que exige rol ADMIN, y el invitado nunca podía
 * registrarse. La validación devuelve solo lo que la pantalla necesita, no el
 * registro completo de la invitación.
 */
@RestController
@RequestMapping("/api/v1/auth/invitations")
public class InvitationAcceptanceController {

    private final InviteUserUseCase inviteUserUseCase;
    private final SsoUserManagementService userService;
    private final ManageCompanyUseCase companyService;

    public InvitationAcceptanceController(InviteUserUseCase inviteUserUseCase, SsoUserManagementService userService,
            ManageCompanyUseCase companyService) {
        this.inviteUserUseCase = inviteUserUseCase;
        this.userService = userService;
        this.companyService = companyService;
    }

    @GetMapping("/{token}")
    public ResponseEntity<InvitationView> validate(@PathVariable String token) {
        return inviteUserUseCase.validateInvitation(token)
                .map(this::toView)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping("/accept")
    public ResponseEntity<AcceptedUser> accept(@Valid @RequestBody AcceptInvitationRequest request) {
        var invitation = inviteUserUseCase.validateInvitation(request.token());
        if (invitation.isEmpty()) {
            return ResponseEntity.badRequest().build();
        }
        UserInvitation inv = invitation.get();
        User user = userService.createUser(inv.getEmail(), request.fullName(), request.password(),
                UserRole.valueOf(inv.getRole()), inv.getTargetCompanyId());
        inviteUserUseCase.acceptInvitation(request.token());
        return ResponseEntity.ok(new AcceptedUser(user.getEmail(), user.getRole().name()));
    }

    private InvitationView toView(UserInvitation inv) {
        String companyName = companyService.getCompany(inv.getTargetCompanyId()).getRazonSocial();
        return new InvitationView(inv.getEmail(), companyName, inv.getRole(), inv.getExpiresAt());
    }

    public record InvitationView(String email, String companyName, String role, Instant expiresAt) {
    }

    public record AcceptedUser(String email, String role) {
    }

    public record AcceptInvitationRequest(
            @NotBlank String token,
            @Size(max = 120) String fullName,
            @NotBlank @Size(min = 8, max = 72) String password) {
    }
}
