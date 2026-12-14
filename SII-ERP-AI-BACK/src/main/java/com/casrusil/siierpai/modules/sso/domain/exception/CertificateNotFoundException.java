package com.casrusil.siierpai.modules.sso.domain.exception;

import com.casrusil.siierpai.shared.domain.exception.ErrorCodes;
import com.casrusil.siierpai.shared.domain.exception.UnprocessableEntityException;

/**
 * La empresa de la sesión no tiene certificado digital cargado (HTTP 422,
 * código {@link ErrorCodes#CERTIFICATE_NOT_FOUND}).
 */
public class CertificateNotFoundException extends UnprocessableEntityException {

    public static final String DEFAULT_MESSAGE = "La empresa no tiene certificado digital cargado. "
            + "Súbelo en Onboarding: debe ser el certificado del representante legal o de un firmante autorizado.";

    public CertificateNotFoundException() {
        this(DEFAULT_MESSAGE);
    }

    public CertificateNotFoundException(String message) {
        super(message);
        withErrorCode(ErrorCodes.CERTIFICATE_NOT_FOUND);
    }
}
