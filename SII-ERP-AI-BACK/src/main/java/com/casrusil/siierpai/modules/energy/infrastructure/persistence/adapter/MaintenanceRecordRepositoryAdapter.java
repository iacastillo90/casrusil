package com.casrusil.siierpai.modules.energy.infrastructure.persistence.adapter;

import com.casrusil.siierpai.modules.energy.domain.model.StationId;
import com.casrusil.siierpai.modules.energy.domain.model.maintenance.MaintenanceRecord;
import com.casrusil.siierpai.modules.energy.domain.model.maintenance.MaintenanceRecordId;
import com.casrusil.siierpai.modules.energy.domain.model.maintenance.MaintenanceStatus;
import com.casrusil.siierpai.modules.energy.domain.port.out.MaintenanceRecordRepository;
import com.casrusil.siierpai.modules.energy.infrastructure.persistence.entity.MaintenanceRecordEntity;
import com.casrusil.siierpai.modules.energy.infrastructure.persistence.mapper.MaintenanceRecordMapper;
import com.casrusil.siierpai.modules.energy.infrastructure.persistence.repository.JpaMaintenanceRecordRepository;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Adapter implementing the MaintenanceRecordRepository port using JPA.
 */
@Component
public class MaintenanceRecordRepositoryAdapter implements MaintenanceRecordRepository {

    private final JpaMaintenanceRecordRepository jpaRepository;
    private final MaintenanceRecordMapper mapper;

    public MaintenanceRecordRepositoryAdapter(
            JpaMaintenanceRecordRepository jpaRepository,
            MaintenanceRecordMapper mapper) {
        this.jpaRepository = jpaRepository;
        this.mapper = mapper;
    }

    @Override
    public MaintenanceRecord save(MaintenanceRecord record) {
        MaintenanceRecordEntity entity = mapper.toEntity(record);
        MaintenanceRecordEntity saved = jpaRepository.save(entity);
        return mapper.toDomain(saved);
    }

    @Override
    public Optional<MaintenanceRecord> findByIdAndCompanyId(MaintenanceRecordId id, UUID companyId) {
        return jpaRepository.findByIdAndCompanyId(id.getValue(), companyId).map(mapper::toDomain);
    }

    @Override
    public List<MaintenanceRecord> findByStationIdAndCompanyId(StationId stationId, UUID companyId) {
        return jpaRepository.findByStationIdAndCompanyId(stationId.getValue(), companyId).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public List<MaintenanceRecord> findByStatusAndCompanyId(MaintenanceStatus status, UUID companyId) {
        return jpaRepository.findByStatusAndCompanyId(status, companyId).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public List<MaintenanceRecord> findScheduledBetween(UUID companyId, LocalDateTime start, LocalDateTime end) {
        return jpaRepository.findScheduledBetween(companyId, start, end).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public List<MaintenanceRecord> findOverdue(UUID companyId) {
        return jpaRepository.findOverdue(companyId).stream()
                .map(mapper::toDomain)
                .toList();
    }
}
