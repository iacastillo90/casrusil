package com.casrusil.siierpai.modules.integration_sii.domain.port.out;

import com.casrusil.siierpai.modules.integration_sii.domain.model.Caf;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;

import java.util.Optional;

public interface CafRepository {
    void save(CompanyId companyId, Caf caf);

    Optional<Caf> findActiveForFolio(CompanyId companyId, String tipoDte, Long folio);

    /**
     * Toma el siguiente folio autorizado del tipo de documento, no menor que {@code minimumFolio},
     * y lo marca como usado. Vacío si no queda ningún CAF con folios disponibles.
     */
    Optional<Long> allocateNextFolio(CompanyId companyId, String tipoDte, long minimumFolio);

    /** Folios que le quedan a la empresa por tipo de documento (solo CAF legibles). */
    java.util.Map<String, Long> remainingFoliosByType(CompanyId companyId);
}
