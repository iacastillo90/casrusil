package com.casrusil.siierpai.modules.integration_sii.domain.model;

/**
 * Outcome of sending one DTE to the SII.
 *
 * @param success whether the SII accepted the upload
 * @param trackId SII tracking id when available, otherwise {@code null}
 * @param message human-readable detail for the caller (en español)
 * @param errorCode código estable de ErrorCodes cuando falló, o {@code null}
 */
public record DteSendResult(boolean success, String trackId, String message, String errorCode) {

    public DteSendResult(boolean success, String trackId, String message) {
        this(success, trackId, message, null);
    }
}
