package com.casrusil.siierpai.modules.integration_sii.infrastructure.adapter.in.rest.dto;

import com.casrusil.siierpai.modules.integration_sii.domain.model.DteSendResult;

/**
 * Response body for a DTE submission attempt. {@code errorCode} es el código estable
 * (ErrorCodes) cuando el envío falló, p. ej. SII_SENDER_NOT_AUTHORIZED; si no, null.
 */
public record DteSendResultDto(boolean success, String message, String errorCode) {

    public static DteSendResultDto from(DteSendResult result) {
        return new DteSendResultDto(result.success(), result.message(), result.errorCode());
    }
}
