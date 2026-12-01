package com.casrusil.siierpai.modules.integration_chile_data.domain.port.out;

import com.casrusil.siierpai.modules.integration_chile_data.domain.exception.LegalParameterMissingException;
import com.casrusil.siierpai.modules.integration_chile_data.domain.model.IncomeTaxBracket;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Parámetros legales con vigencia (tasas, topes, montos). Reemplaza las tasas
 * fijas en el código (F01–F05 de DEUDA-TECNICA.md).
 */
public interface LegalParameterProvider {

    /** Último valor vigente a {@code date}, si existe. */
    Optional<BigDecimal> find(String code, LocalDate date);

    /** Último valor vigente a {@code date}; si no hay, 422. */
    default BigDecimal require(String code, LocalDate date) {
        return find(code, date).orElseThrow(() -> new LegalParameterMissingException(code, date));
    }

    /** Tramos mensuales del impuesto único vigentes a {@code date}, ordenados; si no hay, 422. */
    List<IncomeTaxBracket> incomeTaxBrackets(LocalDate date);
}
