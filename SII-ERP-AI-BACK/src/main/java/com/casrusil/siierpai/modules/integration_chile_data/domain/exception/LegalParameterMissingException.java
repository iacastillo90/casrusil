package com.casrusil.siierpai.modules.integration_chile_data.domain.exception;

import com.casrusil.siierpai.shared.domain.exception.UnprocessableEntityException;

/**
 * No hay un valor legal vigente cargado para la fecha pedida. Responde 422: el
 * cálculo no se hace con un valor inventado.
 */
public class LegalParameterMissingException extends UnprocessableEntityException {
    public LegalParameterMissingException(String code, java.time.LocalDate date) {
        super("No hay un valor legal vigente para " + code + " al " + date
                + ". Debe cargarse en legal_parameters desde la fuente oficial antes de calcular.");
    }
}
