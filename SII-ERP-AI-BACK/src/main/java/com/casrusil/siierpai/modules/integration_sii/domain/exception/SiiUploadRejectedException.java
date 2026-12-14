package com.casrusil.siierpai.modules.integration_sii.domain.exception;

import com.casrusil.siierpai.shared.domain.exception.IntegrationException;

/**
 * El SII rechazó el upload de un EnvioDTE (respuesta {@code RECEPCIONDTE} con
 * {@code STATUS} distinto de 0). El mensaje va en español y el código es estable.
 */
public class SiiUploadRejectedException extends IntegrationException {

    private final String siiStatus;

    public SiiUploadRejectedException(String errorCode, String siiStatus, String message) {
        super(message);
        this.siiStatus = siiStatus;
        withErrorCode(errorCode);
    }

    /** STATUS devuelto por el SII (texto tal cual), o {@code null} si no vino. */
    public String getSiiStatus() {
        return siiStatus;
    }
}
