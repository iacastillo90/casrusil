package com.casrusil.siierpai.modules.sso.domain.port.out;

import com.casrusil.siierpai.modules.sso.domain.model.CompanyMembership;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.domain.valueobject.UserId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistencia de membresías usuario-empresa (P6).
 */
public interface CompanyMembershipRepository {

    CompanyMembership save(CompanyMembership membership);

    Optional<CompanyMembership> findById(UUID id);

    Optional<CompanyMembership> findByUserIdAndCompanyId(UserId userId, CompanyId companyId);

    /** Todas las membresías del usuario (activas e inactivas), las más antiguas primero. */
    List<CompanyMembership> findByUserId(UserId userId);

    /** Todas las membresías de la empresa (activas e inactivas). */
    List<CompanyMembership> findByCompanyId(CompanyId companyId);
}
