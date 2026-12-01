package com.casrusil.siierpai.modules.integration_sii.domain.exception;

/**
 * La clave de idempotencia ya se usó para emitir un documento con datos
 * distintos. Responde 409: reutilizarla para otro documento es un error del
 * cliente y nunca debe consumir un folio nuevo.
 */
public class IdempotencyKeyConflictException extends IllegalStateException {

    public IdempotencyKeyConflictException(String message) {
        super(message);
    }
}
