package com.casrusil.siierpai.modules.integration_chile_data.domain.port.out;

import com.casrusil.siierpai.modules.integration_chile_data.domain.model.EconomicIndicator;

import java.util.List;

/** Fuente externa de indicadores económicos del día (mindicador.cl). */
public interface EconomicIndicatorsSource {

    /** Nombre de la fuente para mostrar ({@code mindicador.cl}). */
    String name();

    /**
     * Consulta los indicadores del día.
     *
     * @return los valores válidos que informó la fuente, con su fecha
     * @throws com.casrusil.siierpai.shared.domain.exception.IntegrationException si la
     *         fuente no responde o la respuesta no se puede leer
     */
    List<EconomicIndicator> fetchToday();
}
