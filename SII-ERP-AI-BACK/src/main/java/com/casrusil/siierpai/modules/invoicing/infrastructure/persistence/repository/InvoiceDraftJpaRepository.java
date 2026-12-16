package com.casrusil.siierpai.modules.invoicing.infrastructure.persistence.repository;

import com.casrusil.siierpai.modules.invoicing.infrastructure.persistence.entity.InvoiceDraftEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InvoiceDraftJpaRepository extends JpaRepository<InvoiceDraftEntity, UUID> {

    Optional<InvoiceDraftEntity> findByIdAndCompanyId(UUID id, UUID companyId);

    List<InvoiceDraftEntity> findByCompanyIdOrderByCreatedAtDesc(UUID companyId);

    boolean existsByCompanyIdAndSourceTypeAndSourceId(UUID companyId, String sourceType, UUID sourceId);
}
