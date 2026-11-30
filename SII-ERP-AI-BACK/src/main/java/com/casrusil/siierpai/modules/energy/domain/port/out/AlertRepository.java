package com.casrusil.siierpai.modules.energy.domain.port.out;

import com.casrusil.siierpai.modules.energy.domain.model.monitoring.Alert;
import com.casrusil.siierpai.modules.energy.domain.model.monitoring.AlertId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Alertas de energía persistidas en {@code energy_alerts}.
 *
 * <p>C7 / P6: toda lectura recibe la empresa y filtra por {@code company_id}. Una
 * alerta de otra empresa, o sin empresa, no existe para quien consulta.</p>
 */
public interface AlertRepository {
    Alert save(Alert alert);
    Optional<Alert> findByIdAndCompanyId(AlertId id, UUID companyId);
    /** Todas las alertas de la empresa, de la más nueva a la más antigua. */
    List<Alert> findByCompanyId(UUID companyId);
    /** Alertas sin resolver de la empresa, de la más nueva a la más antigua. */
    List<Alert> findActiveByCompanyId(UUID companyId);
}
