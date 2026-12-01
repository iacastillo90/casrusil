package com.casrusil.siierpai.modules.energy.domain.port.out;

import com.casrusil.siierpai.modules.energy.domain.model.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Puerto de Salida: Repositorio de Sesiones de Carga.
 * Define las operaciones de persistencia para sesiones de carga.
 *
 * <p>C7 / P6: las lecturas para usuarios (pantallas, reportes, analítica) reciben
 * siempre la empresa y filtran por {@code charging_sessions.company_id}. Las lecturas
 * por id, estación o conector son del flujo OCPP, que llega desde el cargador sin
 * usuario ni empresa; nunca se exponen tal cual a una pantalla.</p>
 *
 * Patrón: Hexagonal Architecture - Output Port (Repository Pattern)
 * Implementación: En infrastructure/persistence
 */
public interface ChargingSessionRepository {

    /**
     * Guarda o actualiza una sesión de carga.
     */
    ChargingSession save(ChargingSession session);

    /**
     * Busca una sesión por su ID (flujo OCPP).
     */
    Optional<ChargingSession> findById(SessionId sessionId);

    /**
     * Busca la sesión activa en un conector específico (flujo OCPP).
     */
    Optional<ChargingSession> findActiveSessionByConnector(
            StationId stationId,
            OcppIdentifier chargerOcppId,
            ConnectorId connectorId);

    /**
     * Verifica si existe una sesión activa en un conector (flujo OCPP).
     */
    boolean hasActiveSession(StationId stationId, OcppIdentifier chargerOcppId, ConnectorId connectorId);

    /**
     * Sesiones completadas de la empresa iniciadas en el rango.
     */
    List<ChargingSession> findCompletedBetween(UUID companyId, LocalDateTime start, LocalDateTime end);

    /**
     * Sesiones más recientes de la empresa, de la más nueva a la más antigua.
     */
    List<ChargingSession> findRecentByCompanyId(UUID companyId, int limit);

    /**
     * Cantidad de sesiones activas (iniciadas, cargando o suspendidas) de la empresa.
     */
    long countActiveByCompanyId(UUID companyId);
}
