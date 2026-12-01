package com.casrusil.siierpai.modules.sso.domain.port.in;

import com.casrusil.siierpai.modules.sso.domain.model.User;
import com.casrusil.siierpai.modules.sso.domain.model.UserInvitation;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;

import java.time.Instant;

public interface InviteUserUseCase {
    UserInvitation inviteUser(String email, CompanyId companyId, String role);

    /**
     * Datos visibles de una invitación vigente (sin token ni ids internos).
     *
     * @throws com.casrusil.siierpai.shared.domain.exception.ResourceNotFoundException si el token no existe
     * @throws com.casrusil.siierpai.modules.sso.domain.exception.InvitationNoLongerValidException si fue usada o venció
     */
    InvitationPreview previewInvitation(String token);

    /**
     * Acepta la invitación (un solo uso) y crea el usuario en la empresa que invitó.
     * Lo puede llamar el invitado sin sesión.
     */
    AcceptedInvitation acceptInvitation(String token, String fullName, String rawPassword);

    /** Resultado de aceptar: el usuario (nuevo o existente) y el rol que recibió en la empresa. */
    record AcceptedInvitation(User user, com.casrusil.siierpai.modules.sso.domain.model.UserRole role,
            boolean existingAccount) {
    }

    /** Invitaciones pendientes y vigentes de la empresa. */
    java.util.List<UserInvitation> pendingInvitations(CompanyId companyId);

    /** Anula una invitación pendiente de la empresa; de otra empresa responde 404. */
    void revokeInvitation(CompanyId companyId, java.util.UUID invitationId);

    /**
     * @param existingAccount true si el email ya tiene cuenta: al aceptar se pide su
     *                        contraseña actual y se agrega la empresa a esa cuenta (P6)
     */
    record InvitationPreview(String email, String role, String companyName, Instant expiresAt,
            boolean existingAccount) {
    }
}
