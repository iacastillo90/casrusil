package com.casrusil.siierpai.modules.sso.infrastructure.web.dto;

import com.casrusil.siierpai.modules.sso.domain.model.User;

import java.util.UUID;

/**
 * Usuario de la empresa tal como sale por la API (C6).
 *
 * <p>
 * Nunca se devuelve la entidad {@link User}: trae el hash de la contraseña y las
 * preferencias internas. Este DTO expone solo identidad, rol y estado.
 * </p>
 *
 * @param id       ID del usuario
 * @param email    email (nombre de usuario)
 * @param fullName nombre completo
 * @param role     rol dentro de la empresa
 * @param active   {@code false} si está desactivado o con la invitación pendiente
 */
public record CompanyUserResponse(UUID id, String email, String fullName, String role, boolean active) {

    public static CompanyUserResponse from(User user) {
        return new CompanyUserResponse(
                user.getId().getValue(),
                user.getEmail(),
                user.getFullName(),
                user.getRole() != null ? user.getRole().name() : null,
                user.isActive());
    }

    /**
     * Usuario visto desde una empresa (P6): rol y estado son los de su membresía en ella.
     * Un usuario desactivado en esta empresa aparece inactivo aunque tenga otras empresas.
     */
    public static CompanyUserResponse from(User user,
            com.casrusil.siierpai.modules.sso.domain.model.CompanyMembership membership) {
        return new CompanyUserResponse(
                user.getId().getValue(),
                user.getEmail(),
                user.getFullName(),
                membership.getRole().name(),
                user.isActive() && membership.isActive());
    }
}
