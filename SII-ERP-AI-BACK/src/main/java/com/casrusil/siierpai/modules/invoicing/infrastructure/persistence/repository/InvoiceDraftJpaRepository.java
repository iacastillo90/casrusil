package com.casrusil.siierpai.modules.invoicing.infrastructure.persistence.repository;

import com.casrusil.siierpai.modules.invoicing.infrastructure.persistence.entity.InvoiceDraftEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface InvoiceDraftJpaRepository extends JpaRepository<InvoiceDraftEntity, UUID> {

    Optional<InvoiceDraftEntity> findByCompanyIdAndId(UUID companyId, UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM InvoiceDraftEntity d WHERE d.companyId = :companyId AND d.id = :id")
    Optional<InvoiceDraftEntity> findForUpdate(@Param("companyId") UUID companyId, @Param("id") UUID id);

    Optional<InvoiceDraftEntity> findByCompanyIdAndQuoteId(UUID companyId, UUID quoteId);

    List<InvoiceDraftEntity> findByCompanyIdOrderByCreatedAtDesc(UUID companyId);

    List<InvoiceDraftEntity> findByCompanyIdAndStatusOrderByCreatedAtDesc(UUID companyId, String status);
}
