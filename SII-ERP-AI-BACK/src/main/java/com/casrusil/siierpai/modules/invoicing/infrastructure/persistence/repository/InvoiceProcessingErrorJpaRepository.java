package com.casrusil.siierpai.modules.invoicing.infrastructure.persistence.repository;

import com.casrusil.siierpai.modules.invoicing.infrastructure.persistence.entity.InvoiceProcessingErrorEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Repository
public interface InvoiceProcessingErrorJpaRepository extends JpaRepository<InvoiceProcessingErrorEntity, UUID> {

    List<InvoiceProcessingErrorEntity> findByCompanyIdAndResolvedAtIsNullOrderByOccurredAtDesc(UUID companyId);

    @Modifying
    @Query("UPDATE InvoiceProcessingErrorEntity e SET e.resolvedAt = :at "
            + "WHERE e.companyId = :companyId AND e.id = :id AND e.resolvedAt IS NULL")
    int resolve(@Param("companyId") UUID companyId, @Param("id") UUID id, @Param("at") Instant at);

    @Modifying
    @Query("UPDATE InvoiceProcessingErrorEntity e SET e.resolvedAt = :at "
            + "WHERE e.companyId = :companyId AND e.source = :source AND e.reference = :reference "
            + "AND e.resolvedAt IS NULL")
    int resolveByReference(@Param("companyId") UUID companyId, @Param("source") String source,
            @Param("reference") String reference, @Param("at") Instant at);
}
