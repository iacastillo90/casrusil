package com.casrusil.siierpai.modules.sso.infrastructure.web.dto;

import java.util.List;
import java.util.UUID;

/**
 * Respuesta de {@code GET /api/v1/auth/me}.
 *
 * <p>
 * Solo expone datos de identidad y contexto necesarios para el frontend. Nunca
 * incluye el token JWT, el hash de la contraseña ni preferencias internas.
 * </p>
 *
 * @param id        ID del usuario autenticado
 * @param email     email del usuario
 * @param name      nombre completo
 * @param role      rol del usuario en la empresa activa
 * @param companyId ID de la empresa activa
 * @param companies empresas a las que el usuario puede entrar, cada una con su rol
 *                  (membresías activas de empresas activas, P6)
 */
public record MeResponse(
        UUID id,
        String email,
        String name,
        String role,
        UUID companyId,
        List<CompanySummary> companies) {

    /**
     * Resumen de empresa seguro para el frontend.
     *
     * @param id           ID de la empresa
     * @param name         razón social
     * @param rut          RUT
     * @param role         rol del usuario en esa empresa
     * @param membershipId membresía a enviar a {@code POST /auth/switch-company} para
     *                     cambiar a esta empresa
     * @param current      true si es la empresa activa de la sesión
     */
    public record CompanySummary(UUID id, String name, String rut, String role, UUID membershipId,
            boolean current) {
    }
}
