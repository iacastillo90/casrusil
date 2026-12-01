package com.casrusil.siierpai.modules.energy.infrastructure.persistence.repository;

import com.casrusil.siierpai.modules.energy.domain.model.maintenance.MaintenanceStatus;
import com.casrusil.siierpai.modules.energy.infrastructure.persistence.entity.MaintenanceRecordEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository for MaintenanceRecordEntity.
 */
@Repository
public interface JpaMaintenanceRecordRepository extends JpaRepository<MaintenanceRecordEntity, UUID> {

    Optional<MaintenanceRecordEntity> findByIdAndCompanyId(UUID id, UUID companyId);

    List<MaintenanceRecordEntity> findByStationIdAndCompanyId(UUID stationId, UUID companyId);

    List<MaintenanceRecordEntity> findByStatusAndCompanyId(MaintenanceStatus status, UUID companyId);

    @Query("SELECT m FROM MaintenanceRecordEntity m WHERE m.companyId = :companyId AND m.status = 'SCHEDULED' AND m.scheduledDate BETWEEN :start AND :end ORDER BY m.scheduledDate ASC")
    List<MaintenanceRecordEntity> findScheduledBetween(
            @Param("companyId") UUID companyId,
            @Param("start") LocalDateTime start,
            @Param("end") LocalDateTime end);

    @Query("SELECT m FROM MaintenanceRecordEntity m WHERE m.companyId = :companyId AND m.status = 'SCHEDULED' AND m.scheduledDate < CURRENT_TIMESTAMP ORDER BY m.scheduledDate ASC")
    List<MaintenanceRecordEntity> findOverdue(@Param("companyId") UUID companyId);
}
