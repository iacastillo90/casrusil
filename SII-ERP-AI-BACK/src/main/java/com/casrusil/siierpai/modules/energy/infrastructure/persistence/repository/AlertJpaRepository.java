package com.casrusil.siierpai.modules.energy.infrastructure.persistence.repository;

import com.casrusil.siierpai.modules.energy.infrastructure.persistence.entity.AlertEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** C7 / P6: toda consulta filtra por {@code companyId}. */
@Repository
public interface AlertJpaRepository extends JpaRepository<AlertEntity, UUID> {

    Optional<AlertEntity> findByIdAndCompanyId(UUID id, UUID companyId);

    List<AlertEntity> findByCompanyIdOrderByCreatedAtDesc(UUID companyId);

    @Query("SELECT a FROM AlertEntity a WHERE a.companyId = :companyId AND a.resolvedAt IS NULL ORDER BY a.createdAt DESC")
    List<AlertEntity> findActiveByCompanyId(UUID companyId);
}
