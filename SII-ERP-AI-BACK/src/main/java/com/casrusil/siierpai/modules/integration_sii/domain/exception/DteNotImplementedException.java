package com.casrusil.siierpai.modules.integration_sii.domain.exception;

/**
 * Funcionalidad tributaria que todavía no está implementada (o cuya
 * especificación oficial no se pudo confirmar). La API responde 501 con el
 * motivo, en vez de simular un éxito.
 */
public class DteNotImplementedException extends RuntimeException {

    public DteNotImplementedException(String message) {
        super(message);
    }
}
