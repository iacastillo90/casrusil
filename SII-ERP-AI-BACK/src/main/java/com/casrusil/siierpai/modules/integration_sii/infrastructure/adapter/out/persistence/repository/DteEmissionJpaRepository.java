package com.casrusil.siierpai.modules.integration_sii.infrastructure.adapter.out.persistence.repository;

import com.casrusil.siierpai.modules.integration_sii.infrastructure.adapter.out.persistence.entity.DteEmissionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface DteEmissionJpaRepository extends JpaRepository<DteEmissionEntity, UUID> {

    Optional<DteEmissionEntity> findByCompanyIdAndIdempotencyKey(UUID companyId, String idempotencyKey);

    Optional<DteEmissionEntity> findFirstByCompanyIdAndInvoiceIdOrderByCreatedAtDesc(UUID companyId, UUID invoiceId);
}
