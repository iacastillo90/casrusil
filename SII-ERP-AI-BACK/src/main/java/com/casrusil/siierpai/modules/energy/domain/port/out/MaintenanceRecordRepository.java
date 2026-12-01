package com.casrusil.siierpai.modules.energy.domain.port.out;

import com.casrusil.siierpai.modules.energy.domain.model.StationId;
import com.casrusil.siierpai.modules.energy.domain.model.maintenance.MaintenanceRecord;
import com.casrusil.siierpai.modules.energy.domain.model.maintenance.MaintenanceRecordId;
import com.casrusil.siierpai.modules.energy.domain.model.maintenance.MaintenanceStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Repository port for MaintenanceRecord persistence.
 */
public interface MaintenanceRecordRepository {

    MaintenanceRecord save(MaintenanceRecord record);

    /** C7 / P6: la mantención si es de la empresa; de otra empresa se comporta como inexistente. */
    Optional<MaintenanceRecord> findByIdAndCompanyId(MaintenanceRecordId id, java.util.UUID companyId);

    List<MaintenanceRecord> findByStationIdAndCompanyId(StationId stationId, java.util.UUID companyId);

    List<MaintenanceRecord> findByStatusAndCompanyId(MaintenanceStatus status, java.util.UUID companyId);

    List<MaintenanceRecord> findScheduledBetween(java.util.UUID companyId, LocalDateTime start, LocalDateTime end);

    List<MaintenanceRecord> findOverdue(java.util.UUID companyId);
}
