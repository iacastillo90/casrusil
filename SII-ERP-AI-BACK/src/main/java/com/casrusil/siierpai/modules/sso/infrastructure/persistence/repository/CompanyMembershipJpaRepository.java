package com.casrusil.siierpai.modules.sso.infrastructure.persistence.repository;

import com.casrusil.siierpai.modules.sso.infrastructure.persistence.entity.CompanyMembershipEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface CompanyMembershipJpaRepository extends JpaRepository<CompanyMembershipEntity, UUID> {

    Optional<CompanyMembershipEntity> findByUserIdAndCompanyId(UUID userId, UUID companyId);

    List<CompanyMembershipEntity> findByUserIdOrderByCreatedAtAsc(UUID userId);

    List<CompanyMembershipEntity> findByCompanyIdOrderByCreatedAtAsc(UUID companyId);

    /** Rol si membresía, usuario y empresa están activos (una consulta por índice único). */
    @org.springframework.data.jpa.repository.Query(value = """
            SELECT m.role FROM sso.company_memberships m
              JOIN sso.users u ON u.id = m.user_id
              JOIN sso.companies c ON c.id = m.company_id
             WHERE m.user_id = :userId AND m.company_id = :companyId
               AND m.is_active AND u.is_active AND c.is_active
            """, nativeQuery = true)
    Optional<String> findEffectiveRole(@org.springframework.data.repository.query.Param("userId") UUID userId,
            @org.springframework.data.repository.query.Param("companyId") UUID companyId);
}
