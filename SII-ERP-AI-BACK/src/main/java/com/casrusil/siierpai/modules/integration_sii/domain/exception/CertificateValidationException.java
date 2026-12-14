package com.casrusil.siierpai.modules.integration_sii.domain.exception;

import com.casrusil.siierpai.shared.domain.exception.BusinessValidationException;

/**
 * El certificado digital (.p12) no se puede usar: archivo inválido, contraseña
 * incorrecta, vencido o sin RUT legible. Siempre lleva un código estable de
 * {@link com.casrusil.siierpai.shared.domain.exception.ErrorCodes} y un mensaje en
 * español apto para mostrar al usuario (HTTP 400 vía GlobalExceptionHandler).
 */
public class CertificateValidationException extends BusinessValidationException {

    public CertificateValidationException(String errorCode, String message) {
        super(message);
        withErrorCode(errorCode);
    }

    public CertificateValidationException(String errorCode, String message, Throwable cause) {
        super(message, cause);
        withErrorCode(errorCode);
    }
}
