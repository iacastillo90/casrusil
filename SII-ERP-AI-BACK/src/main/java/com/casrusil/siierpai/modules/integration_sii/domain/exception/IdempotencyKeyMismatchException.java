package com.casrusil.siierpai.modules.integration_sii.domain.exception;

import com.casrusil.siierpai.shared.domain.exception.UnprocessableEntityException;

/**
 * La clave de idempotencia ya se usó con un contenido distinto. Responde 422
 * (como recomienda el borrador IETF "The Idempotency-Key HTTP Header Field")
 * y no emite nada.
 */
public class IdempotencyKeyMismatchException extends UnprocessableEntityException {

    public IdempotencyKeyMismatchException(String message) {
        super(message);
    }
}
