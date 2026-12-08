package com.casrusil.siierpai.modules.integration_chile_data.domain.port.out;

import com.casrusil.siierpai.modules.integration_chile_data.domain.model.EconomicIndicator;

import java.util.Collection;
import java.util.Optional;

/** Persistencia de los valores de indicadores obtenidos de la fuente (B24). */
public interface EconomicIndicatorStore {

    /** Guarda (o actualiza) cada valor por código y fecha. */
    void saveAll(Collection<EconomicIndicator> indicators);

    /** Valor más reciente guardado del indicador (por fecha del valor). */
    Optional<EconomicIndicator> findLatest(String code);
}
