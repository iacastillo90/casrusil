package com.casrusil.siierpai.modules.integration_chile_data.domain.port.out;

import com.casrusil.siierpai.modules.integration_chile_data.domain.model.EconomicIndicator;
import com.casrusil.siierpai.modules.integration_chile_data.domain.model.EconomicIndicatorsSnapshot;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

/**
 * Puerto para obtener indicadores económicos (UF, Dólar, UTM).
 *
 * <p>B24: si la fuente no responde, el proveedor entrega el último valor guardado con
 * su fecha o nada. Nunca devuelve valores fijos como si fueran reales.</p>
 */
public interface EconomicIndicatorsProvider {

    /** Indicadores disponibles ahora, con su estado y la fecha de cada valor. */
    EconomicIndicatorsSnapshot current();

    /**
     * Valores disponibles por código ({@code uf}, {@code dolar}, {@code utm}).
     *
     * <p>La fuente sólo informa el día en curso: {@code date} no permite consultar
     * fechas pasadas. Un indicador no disponible no aparece en el mapa.</p>
     *
     * @param date se conserva por compatibilidad; no cambia el resultado
     * @return valores disponibles (puede estar vacío)
     */
    default Map<String, BigDecimal> getIndicators(LocalDate date) {
        Map<String, BigDecimal> values = new HashMap<>();
        for (EconomicIndicator indicator : current().indicators().values()) {
            values.put(indicator.code(), indicator.value());
        }
        return values;
    }

    /** Valor de la UF disponible, o {@code null}. */
    default BigDecimal getUF() {
        return current().valueOf(EconomicIndicator.UF);
    }

    /** Valor del dólar disponible, o {@code null}. */
    default BigDecimal getUSD() {
        return current().valueOf(EconomicIndicator.DOLAR);
    }
}
