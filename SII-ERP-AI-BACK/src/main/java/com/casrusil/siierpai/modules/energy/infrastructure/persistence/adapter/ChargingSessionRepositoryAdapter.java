package com.casrusil.siierpai.modules.energy.infrastructure.persistence.adapter;

import com.casrusil.siierpai.modules.energy.domain.model.*;
import com.casrusil.siierpai.modules.energy.domain.port.out.ChargingSessionRepository;
import com.casrusil.siierpai.modules.energy.infrastructure.persistence.mapper.ChargingSessionMapper;
import com.casrusil.siierpai.modules.energy.infrastructure.persistence.repository.ChargingSessionJpaRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Adapter: Implementación del puerto ChargingSessionRepository usando Spring
 * Data JPA.
 * 
 * Patrón: Hexagonal Architecture - Adapter (Output)
 */
@Component
@Transactional
public class ChargingSessionRepositoryAdapter implements ChargingSessionRepository {

    private final ChargingSessionJpaRepository jpaRepository;
    private final ChargingSessionMapper mapper;

    public ChargingSessionRepositoryAdapter(
            ChargingSessionJpaRepository jpaRepository,
            ChargingSessionMapper mapper) {
        this.jpaRepository = jpaRepository;
        this.mapper = mapper;
    }

    @Override
    public ChargingSession save(ChargingSession session) {
        var entity = mapper.toEntity(session);
        var saved = jpaRepository.save(entity);
        return mapper.toDomain(saved);
    }

    @Override
    public Optional<ChargingSession> findById(SessionId sessionId) {
        return jpaRepository.findById(sessionId.getValue())
                .map(mapper::toDomain);
    }

    @Override
    public Optional<ChargingSession> findActiveSessionByConnector(
            StationId stationId,
            OcppIdentifier chargerOcppId,
            ConnectorId connectorId) {
        return jpaRepository.findActiveSessionByConnector(
                stationId.getValue(),
                chargerOcppId.getValue(),
                connectorId.getValue()).map(mapper::toDomain);
    }

    @Override
    public boolean hasActiveSession(StationId stationId, OcppIdentifier chargerOcppId, ConnectorId connectorId) {
        return jpaRepository.hasActiveSession(
                stationId.getValue(),
                chargerOcppId.getValue(),
                connectorId.getValue());
    }

    @Override
    public List<ChargingSession> findCompletedBetween(UUID companyId, LocalDateTime start, LocalDateTime end) {
        Objects.requireNonNull(companyId, "companyId requerido");
        return jpaRepository.findCompletedByCompanyId(companyId, start, end).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public List<ChargingSession> findRecentByCompanyId(UUID companyId, int limit) {
        Objects.requireNonNull(companyId, "companyId requerido");
        return jpaRepository.findRecentByCompanyId(companyId, PageRequest.of(0, Math.max(1, limit))).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public long countActiveByCompanyId(UUID companyId) {
        Objects.requireNonNull(companyId, "companyId requerido");
        return jpaRepository.countActiveByCompanyId(companyId);
    }
}
