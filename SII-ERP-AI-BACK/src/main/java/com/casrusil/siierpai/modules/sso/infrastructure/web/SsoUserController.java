package com.casrusil.siierpai.modules.sso.infrastructure.web;

import jakarta.validation.Valid;

import com.casrusil.siierpai.modules.sso.application.service.SsoUserManagementService;
import com.casrusil.siierpai.modules.sso.domain.model.User;
import com.casrusil.siierpai.modules.sso.domain.model.UserRole;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.domain.valueobject.UserId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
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
    private final com.casrusil.siierpai.modules.sso.infrastructure.security.ActiveUserCache activeUserCache;

    public SsoUserController(SsoUserManagementService userService,
            com.casrusil.siierpai.modules.sso.domain.port.in.InviteUserUseCase inviteUserUseCase,
            com.casrusil.siierpai.modules.sso.infrastructure.security.ActiveUserCache activeUserCache) {
        this.userService = userService;
        this.inviteUserUseCase = inviteUserUseCase;
        this.activeUserCache = activeUserCache;
    }

    @PostMapping
    public ResponseEntity<User> createUser(@Valid @RequestBody CreateUserRequest request) {
        CompanyId companyId = CompanyContext.getCompanyId();
        if (companyId == null) {
            return ResponseEntity.status(403).build();
        }
        User user = userService.createUser(request.email(), request.fullName(), request.password(), request.role(),
                companyId);
        return ResponseEntity.ok(user);
    }

    @PutMapping("/{id}/role")
    public ResponseEntity<User> updateRole(@PathVariable UUID id, @Valid @RequestBody UpdateRoleRequest request) {
        User user = userService.updateUser(new UserId(id), null, request.role());
        activeUserCache.evict(new UserId(id));
        return ResponseEntity.ok(user);
    }

    /** Quita el acceso a un usuario de la empresa (se desactiva, no se borra). */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deactivateUser(@PathVariable UUID id) {
        UserId requestedBy = com.casrusil.siierpai.shared.infrastructure.context.UserContext.requireAuthenticatedUserId();
        userService.deactivateUser(new UserId(id), requestedBy);
        activeUserCache.evict(new UserId(id));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/invite")
    public ResponseEntity<Void> inviteUser(@Valid @RequestBody InviteUserRequest request) {
        CompanyId companyId = CompanyContext.getCompanyId();
        if (companyId == null) {
            return ResponseEntity.status(403).build();
        }
        inviteUserUseCase.inviteUser(request.email(), companyId, request.role().name());
        return ResponseEntity.ok().build();
    }

    // La validación y el registro del invitado están en InvitationAcceptanceController
    // (/api/v1/auth/invitations), que es público. Aquí exigían rol ADMIN.

    public record CreateUserRequest(
            @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Email String email,
            String fullName,
            @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(min = 8, max = 72) String password,
            @jakarta.validation.constraints.NotNull UserRole role) {
    }

    public record UpdateRoleRequest(@jakarta.validation.constraints.NotNull UserRole role) {
    }

    public record InviteUserRequest(
            @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Email String email,
            @jakarta.validation.constraints.NotNull UserRole role) {
    }

}
