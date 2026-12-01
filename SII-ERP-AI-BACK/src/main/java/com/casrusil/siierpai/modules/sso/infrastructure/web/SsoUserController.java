package com.casrusil.siierpai.modules.sso.infrastructure.web;

import jakarta.validation.Valid;

import com.casrusil.siierpai.modules.sso.application.service.SsoUserManagementService;
import com.casrusil.siierpai.modules.sso.domain.model.User;
import com.casrusil.siierpai.modules.sso.domain.model.UserRole;
import com.casrusil.siierpai.modules.sso.infrastructure.web.dto.CompanyUserResponse;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.domain.valueobject.UserId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/**
 * Controlador REST para gestión de usuarios.
 * 
 * <p>
 * Permite crear nuevos usuarios y gestionar roles dentro de la empresa actual.
 * 
 * <h2>Endpoints:</h2>
 * <ul>
 * <li>{@code POST /api/v1/users}: Crear nuevo usuario.</li>
 * <li>{@code PUT /api/v1/users/{id}/role}: Actualizar rol de usuario.</li>
 * </ul>
 * 
 * @see UserManagementService
 * @since 1.0
 */
@RestController
@RequestMapping("/api/v1/sso/users")
@Tag(name = "SSO Users", description = "SSO user management operations")
@PreAuthorize("hasRole('ADMIN')")
public class SsoUserController {

    private final SsoUserManagementService userService;
    private final com.casrusil.siierpai.modules.sso.domain.port.in.InviteUserUseCase inviteUserUseCase;

    public SsoUserController(SsoUserManagementService userService,
            com.casrusil.siierpai.modules.sso.domain.port.in.InviteUserUseCase inviteUserUseCase) {
        this.userService = userService;
        this.inviteUserUseCase = inviteUserUseCase;
    }

    @PostMapping
    public ResponseEntity<CompanyUserResponse> createUser(@Valid @RequestBody CreateUserRequest request) {
        CompanyId companyId = CompanyContext.getCompanyId();
        if (companyId == null) {
            return ResponseEntity.status(403).build();
        }
        User user = userService.createUser(request.email(), request.fullName(), request.password(), request.role(),
                companyId);
        return ResponseEntity.ok(CompanyUserResponse.from(user));
    }

    @PutMapping("/{id}/role")
    public ResponseEntity<CompanyUserResponse> updateRole(@PathVariable UUID id,
            @Valid @RequestBody UpdateRoleRequest request) {
        var member = userService.changeRole(new UserId(id), request.role());
        return ResponseEntity.ok(CompanyUserResponse.from(member.user(), member.membership()));
    }

    /**
     * Desactiva (soft delete) un usuario de la empresa. Solo ADMIN y nunca el
     * propio usuario autenticado.
     */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deactivateUser(@PathVariable UUID id) {
        UserId requesterId = currentUserId();
        if (requesterId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (requesterId.getValue().equals(id)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).build();
        }

        userService.deactivateUser(new UserId(id), requesterId);
        return ResponseEntity.noContent().build();
    }

    private UserId currentUserId() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null
                || !(authentication.getPrincipal() instanceof UserId userId)) {
            return null;
        }
        return userId;
    }

    /**
     * Invita un email a la empresa activa con un rol (P6). Si el email ya tiene cuenta en
     * otra empresa, al aceptar se le agrega esta empresa. Reinvitar anula la invitación
     * pendiente anterior. Ya miembro activo: 409.
     */
    @PostMapping("/invite")
    public ResponseEntity<InvitationSummary> inviteUser(@Valid @RequestBody InviteUserRequest request) {
        CompanyId companyId = CompanyContext.getCompanyId();
        if (companyId == null) {
            return ResponseEntity.status(403).build();
        }
        if (request.email() == null || request.email().isBlank() || request.role() == null) {
            return ResponseEntity.badRequest().build();
        }
        var invitation = inviteUserUseCase.inviteUser(request.email(), companyId, request.role().name());
        return ResponseEntity.ok(InvitationSummary.from(invitation));
    }

    /** Invitaciones pendientes y vigentes de la empresa activa (sin el token). */
    @GetMapping("/invitations")
    public ResponseEntity<java.util.List<InvitationSummary>> pendingInvitations() {
        CompanyId companyId = CompanyContext.getCompanyId();
        if (companyId == null) {
            return ResponseEntity.status(403).build();
        }
        return ResponseEntity.ok(inviteUserUseCase.pendingInvitations(companyId).stream()
                .map(InvitationSummary::from)
                .toList());
    }

    /** Anula una invitación pendiente de la empresa activa; de otra empresa responde 404. */
    @DeleteMapping("/invitations/{invitationId}")
    public ResponseEntity<Void> revokeInvitation(@PathVariable UUID invitationId) {
        CompanyId companyId = CompanyContext.getCompanyId();
        if (companyId == null) {
            return ResponseEntity.status(403).build();
        }
        inviteUserUseCase.revokeInvitation(companyId, invitationId);
        return ResponseEntity.noContent().build();
    }

    // La validación y aceptación de invitaciones son públicas (el invitado no tiene
    // sesión): ver InvitationController en /api/v1/auth/invitations (R11).

    public record CreateUserRequest(String email, String fullName, String password, UserRole role) {
    }

    public record UpdateRoleRequest(UserRole role) {
    }

    public record InviteUserRequest(String email, UserRole role) {
    }

    /** Invitación sin el token (el token solo viaja en el correo al invitado). */
    public record InvitationSummary(UUID id, String email, String role, String status, java.time.Instant expiresAt) {
        static InvitationSummary from(com.casrusil.siierpai.modules.sso.domain.model.UserInvitation invitation) {
            return new InvitationSummary(invitation.getId(), invitation.getEmail(), invitation.getRole(),
                    invitation.getStatus().name(), invitation.getExpiresAt());
        }
    }
}
