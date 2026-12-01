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
}
