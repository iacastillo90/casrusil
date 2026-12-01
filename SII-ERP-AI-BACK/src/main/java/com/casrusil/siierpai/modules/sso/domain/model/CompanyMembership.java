package com.casrusil.siierpai.modules.sso.domain.model;

import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.domain.valueobject.UserId;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Membresía de un usuario en una empresa, con el rol que tiene en ESA empresa (P6).
 *
 * <p>Un contador puede pertenecer a varias empresas con un rol distinto en cada una. La
 * empresa activa de la sesión viaja en el JWT junto con el rol de su membresía; la
 * membresía es lo que se valida al iniciar sesión, al consultar {@code /auth/me} y al
 * cambiar de empresa.</p>
 *
 * <ul>
 * <li>Un usuario tiene a lo más una membresía por empresa.</li>
 * <li>Una membresía inactiva no permite entrar a esa empresa.</li>
 * </ul>
 */
public class CompanyMembership {

    private final UUID id;
    private final UserId userId;
    private final CompanyId companyId;
    private UserRole role;
    private boolean active;
    private final Instant createdAt;

    public CompanyMembership(UUID id, UserId userId, CompanyId companyId, UserRole role, boolean active,
            Instant createdAt) {
        this.id = Objects.requireNonNull(id, "id");
        this.userId = Objects.requireNonNull(userId, "userId");
        this.companyId = Objects.requireNonNull(companyId, "companyId");
        this.role = Objects.requireNonNull(role, "role");
        this.active = active;
        this.createdAt = createdAt != null ? createdAt : Instant.now();
    }

    public static CompanyMembership create(UserId userId, CompanyId companyId, UserRole role) {
        return new CompanyMembership(UUID.randomUUID(), userId, companyId, role, true, Instant.now());
    }

    public void changeRole(UserRole newRole) {
        this.role = Objects.requireNonNull(newRole, "role");
    }

    public void activate() {
        this.active = true;
    }

    public void deactivate() {
        this.active = false;
    }

    public UUID getId() {
        return id;
    }

    public UserId getUserId() {
        return userId;
    }

    public CompanyId getCompanyId() {
        return companyId;
    }

    public UserRole getRole() {
        return role;
    }

    public boolean isActive() {
        return active;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
