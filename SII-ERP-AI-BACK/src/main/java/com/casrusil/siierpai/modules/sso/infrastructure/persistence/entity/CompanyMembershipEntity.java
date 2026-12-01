package com.casrusil.siierpai.modules.sso.infrastructure.persistence.entity;

import com.casrusil.siierpai.modules.sso.domain.model.UserRole;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.util.UUID;

/**
 * Entidad JPA de {@code sso.company_memberships}.
 */
@Entity
@Table(name = "company_memberships", schema = "sso", uniqueConstraints = @UniqueConstraint(
        name = "uq_company_memberships_user_company", columnNames = { "user_id", "company_id" }))
public class CompanyMembershipEntity {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private UserRole role;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public CompanyMembershipEntity() {
    }

    public CompanyMembershipEntity(UUID id, UUID userId, UUID companyId, UserRole role, boolean active,
            Instant createdAt) {
        this.id = id;
        this.userId = userId;
        this.companyId = companyId;
        this.role = role;
        this.active = active;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getCompanyId() {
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
