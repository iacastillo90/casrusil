package com.casrusil.siierpai.modules.energy.infrastructure.persistence.repository;

import com.casrusil.siierpai.modules.energy.infrastructure.persistence.entity.ChargingSessionEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA Repository: Sesiones de Carga.
 * Proporciona acceso a datos para ChargingSessionEntity.
 *
 * <p>C7 / P6: toda consulta que no sea del flujo OCPP (id, estación, conector)
 * filtra por {@code companyId}.</p>
 */
@Repository
public interface ChargingSessionJpaRepository extends JpaRepository<ChargingSessionEntity, UUID> {

    /**
     * Busca la sesión activa en un conector específico.
     */
    @Query("""
            SELECT s FROM ChargingSessionEntity s
            WHERE s.stationId = :stationId
            AND s.chargerOcppId = :chargerOcppId
            AND s.connectorNumber = :connectorNumber
            AND s.status IN ('INITIATED', 'CHARGING', 'SUSPENDED')
            """)
    Optional<ChargingSessionEntity> findActiveSessionByConnector(
            UUID stationId,
            String chargerOcppId,
            Integer connectorNumber);

    /**
     * Verifica si existe una sesión activa en un conector.
     */
    @Query("""
            SELECT CASE WHEN COUNT(s) > 0 THEN true ELSE false END
            FROM ChargingSessionEntity s
            WHERE s.stationId = :stationId
            AND s.chargerOcppId = :chargerOcppId
            AND s.connectorNumber = :connectorNumber
            AND s.status IN ('INITIATED', 'CHARGING', 'SUSPENDED')
            """)
    boolean hasActiveSession(UUID stationId, String chargerOcppId, Integer connectorNumber);

    /**
     * Sesiones completadas de la empresa iniciadas en el rango.
     */
    @Query("""
            SELECT s FROM ChargingSessionEntity s
            WHERE s.companyId = :companyId
            AND s.status = 'COMPLETED'
            AND s.startedAt BETWEEN :start AND :end
            ORDER BY s.startedAt DESC
            """)
    List<ChargingSessionEntity> findCompletedByCompanyId(UUID companyId, LocalDateTime start, LocalDateTime end);

    /**
     * Sesiones más recientes de la empresa.
     */
    @Query("""
            SELECT s FROM ChargingSessionEntity s
            WHERE s.companyId = :companyId
            ORDER BY s.startedAt DESC
            """)
    List<ChargingSessionEntity> findRecentByCompanyId(UUID companyId, Pageable pageable);

    /**
     * Cantidad de sesiones activas de la empresa.
     */
    @Query("""
            SELECT COUNT(s) FROM ChargingSessionEntity s
            WHERE s.companyId = :companyId
            AND s.status IN ('INITIATED', 'CHARGING', 'SUSPENDED')
            """)
    long countActiveByCompanyId(UUID companyId);
}
