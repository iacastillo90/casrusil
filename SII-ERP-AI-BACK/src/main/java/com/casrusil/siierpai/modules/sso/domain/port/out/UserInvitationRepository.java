package com.casrusil.siierpai.modules.sso.domain.port.out;

import com.casrusil.siierpai.modules.sso.domain.model.UserInvitation;

import java.util.Optional;

public interface UserInvitationRepository {
    UserInvitation save(UserInvitation invitation);

    Optional<UserInvitation> findByToken(String token);

    Optional<UserInvitation> findById(java.util.UUID id);

    /** Invitaciones pendientes de la empresa (pueden estar vencidas sin marcar). */
    java.util.List<UserInvitation> findPendingByCompany(com.casrusil.siierpai.shared.domain.valueobject.CompanyId companyId);
}
