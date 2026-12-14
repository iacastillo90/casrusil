package com.casrusil.siierpai.shared.domain.exception;

/**
 * La operación no se puede hacer en el estado actual (HTTP 409), con un mensaje en
 * español y un código estable de {@link ErrorCodes}.
 */
public class ConflictException extends DomainException {

    public ConflictException(String errorCode, String message) {
        super(message);
        withErrorCode(errorCode);
    }
}
