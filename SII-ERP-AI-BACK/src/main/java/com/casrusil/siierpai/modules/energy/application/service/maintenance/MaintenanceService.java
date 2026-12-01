package com.casrusil.siierpai.modules.energy.application.service.maintenance;

import com.casrusil.siierpai.modules.energy.domain.event.MaintenanceEvent;
import com.casrusil.siierpai.modules.energy.domain.model.StationId;
import com.casrusil.siierpai.modules.energy.domain.model.maintenance.MaintenanceRecord;
import com.casrusil.siierpai.modules.energy.domain.model.maintenance.MaintenanceRecordId;
import com.casrusil.siierpai.modules.energy.domain.model.maintenance.MaintenanceStatus;
import com.casrusil.siierpai.modules.energy.domain.model.maintenance.MaintenanceType;
import com.casrusil.siierpai.modules.energy.domain.port.out.MaintenanceRecordRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import com.casrusil.siierpai.shared.domain.exception.ResourceNotFoundException;

/**
 * Service for managing charger maintenance.
 */
@Service
@Transactional
public class MaintenanceService {

    private static final Logger logger = LoggerFactory.getLogger(MaintenanceService.class);

    private final MaintenanceRecordRepository maintenanceRecordRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final com.casrusil.siierpai.modules.energy.domain.port.out.ChargingStationRepository stationRepository;

    public MaintenanceService(
            MaintenanceRecordRepository maintenanceRecordRepository,
            ApplicationEventPublisher eventPublisher,
            com.casrusil.siierpai.modules.energy.domain.port.out.ChargingStationRepository stationRepository) {
        this.maintenanceRecordRepository = maintenanceRecordRepository;
        this.eventPublisher = eventPublisher;
        this.stationRepository = stationRepository;
    }

    /**
     * Schedules maintenance for a station.
     */
    public MaintenanceRecord scheduleMaintenance(
            UUID companyId,
            StationId stationId,
            MaintenanceType type,
            LocalDateTime scheduledDate,
            String description) {

        logger.info("Scheduling {} maintenance for station {} on {}",
                type, stationId, scheduledDate);

        // C7 / P6: solo se agenda en una estación de la empresa; otra empresa = inexistente.
        boolean ownStation = stationRepository.findById(stationId)
                .map(st -> companyId.equals(st.getCompanyId()))
                .orElse(false);
        if (!ownStation) {
            throw new ResourceNotFoundException("Estación no encontrada");
        }

        MaintenanceRecord record = MaintenanceRecord.schedule(
                companyId,
                stationId,
                type,
                scheduledDate,
                description);

        MaintenanceRecord saved = maintenanceRecordRepository.save(record);

        // Publish event
        eventPublisher.publishEvent(new MaintenanceEvent.MaintenanceScheduled(
                saved.getId(),
                saved.getStationId(),
                saved.getType(),
                saved.getScheduledDate(),
                saved.getDescription()));

        return saved;
    }

    /**
     * Starts a maintenance task.
     */
    public MaintenanceRecord startMaintenance(UUID companyId, MaintenanceRecordId id, String technician) {
        logger.info("Starting maintenance {} with technician {}", id, technician);

        MaintenanceRecord record = maintenanceRecordRepository.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new ResourceNotFoundException("Mantención no encontrada"));

        record.start(technician);
        MaintenanceRecord saved = maintenanceRecordRepository.save(record);

        // Publish event
        eventPublisher.publishEvent(new MaintenanceEvent.MaintenanceStarted(
                saved.getId(),
                saved.getStationId(),
                saved.getTechnician(),
                saved.getStartedAt()));

        return saved;
    }

    /**
     * Completes a maintenance task.
     */
    public MaintenanceRecord completeMaintenance(
            UUID companyId,
            MaintenanceRecordId id,
            String notes,
            BigDecimal cost) {

        logger.info("Completing maintenance {}", id);

        MaintenanceRecord record = maintenanceRecordRepository.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new ResourceNotFoundException("Mantención no encontrada"));

        record.complete(notes, cost);
        MaintenanceRecord saved = maintenanceRecordRepository.save(record);

        // Publish event
        eventPublisher.publishEvent(new MaintenanceEvent.MaintenanceCompleted(
                saved.getId(),
                saved.getStationId(),
                saved.getCost(),
                saved.getNotes(),
                saved.getCompletedAt()));

        return saved;
    }

    /**
     * Marks maintenance as failed.
     */
    public MaintenanceRecord failMaintenance(UUID companyId, MaintenanceRecordId id, String notes) {
        logger.warn("Marking maintenance {} as failed", id);

        MaintenanceRecord record = maintenanceRecordRepository.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new ResourceNotFoundException("Mantención no encontrada"));

        record.fail(notes);
        MaintenanceRecord saved = maintenanceRecordRepository.save(record);

        // Publish event
        eventPublisher.publishEvent(new MaintenanceEvent.MaintenanceFailed(
                saved.getId(),
                saved.getStationId(),
                saved.getNotes(),
                saved.getCompletedAt()));

        return saved;
    }

    /**
     * Cancels a maintenance task.
     */
    public MaintenanceRecord cancelMaintenance(UUID companyId, MaintenanceRecordId id, String reason) {
        logger.info("Cancelling maintenance {}: {}", id, reason);

        MaintenanceRecord record = maintenanceRecordRepository.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new ResourceNotFoundException("Mantención no encontrada"));

        record.cancel(reason);
        MaintenanceRecord saved = maintenanceRecordRepository.save(record);

        // Publish event
        eventPublisher.publishEvent(new MaintenanceEvent.MaintenanceCancelled(
                saved.getId(),
                saved.getStationId(),
                saved.getNotes(),
                saved.getUpdatedAt()));

        return saved;
    }

    /**
     * Gets maintenance history for a station.
     */
    @Transactional(readOnly = true)
    public List<MaintenanceRecord> getMaintenanceHistory(UUID companyId, StationId stationId) {
        return maintenanceRecordRepository.findByStationIdAndCompanyId(stationId, companyId);
    }

    /**
     * Gets upcoming scheduled maintenance.
     */
    @Transactional(readOnly = true)
    public List<MaintenanceRecord> getUpcomingMaintenance(UUID companyId, int days) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime future = now.plusDays(days);

        return maintenanceRecordRepository.findScheduledBetween(companyId, now, future);
    }

    /**
     * Gets overdue maintenance tasks.
     */
    @Transactional(readOnly = true)
    public List<MaintenanceRecord> getOverdueMaintenance(UUID companyId) {
        List<MaintenanceRecord> overdue = maintenanceRecordRepository.findOverdue(companyId);

        // Publish events for newly detected overdue maintenance
        overdue.forEach(record -> {
            eventPublisher.publishEvent(new MaintenanceEvent.MaintenanceOverdue(
                    record.getId(),
                    record.getStationId(),
                    record.getType(),
                    record.getScheduledDate(),
                    LocalDateTime.now()));
        });

        return overdue;
    }

    /**
     * Gets maintenance records by status.
     */
    @Transactional(readOnly = true)
    public List<MaintenanceRecord> getMaintenanceByStatus(UUID companyId, MaintenanceStatus status) {
        return maintenanceRecordRepository.findByStatusAndCompanyId(status, companyId);
    }

    /**
     * Generates maintenance summary for a station.
     */
    @Transactional(readOnly = true)
    public MaintenanceSummary getMaintenanceSummary(UUID companyId, StationId stationId) {
        List<MaintenanceRecord> records = maintenanceRecordRepository.findByStationIdAndCompanyId(stationId, companyId);

        long totalMaintenance = records.size();
        long completedMaintenance = records.stream()
                .filter(r -> r.getStatus() == MaintenanceStatus.COMPLETED)
                .count();

        BigDecimal totalCost = records.stream()
                .filter(r -> r.getCost() != null)
                .map(MaintenanceRecord::getCost)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        LocalDateTime lastMaintenance = records.stream()
                .filter(r -> r.getStatus() == MaintenanceStatus.COMPLETED)
                .map(MaintenanceRecord::getCompletedAt)
                .max(LocalDateTime::compareTo)
                .orElse(null);

        return new MaintenanceSummary(
                stationId,
                totalMaintenance,
                completedMaintenance,
                totalCost,
                lastMaintenance);
    }

    /**
     * Maintenance summary DTO.
     */
    public record MaintenanceSummary(
            StationId stationId,
            long totalMaintenanceCount,
            long completedMaintenanceCount,
            BigDecimal totalCost,
            LocalDateTime lastMaintenanceDate) {
    }
}
