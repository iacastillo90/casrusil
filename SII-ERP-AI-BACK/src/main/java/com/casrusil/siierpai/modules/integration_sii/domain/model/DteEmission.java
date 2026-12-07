package com.casrusil.siierpai.modules.integration_sii.domain.model;

import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;

import java.time.Instant;
import java.util.UUID;

/**
 * Registro de una emisión de DTE.
 *
 * <p>
 * Cumple dos funciones:
 * </p>
 * <ul>
 * <li><b>Idempotencia</b>: la clave ({@code idempotencyKey}) es única por
 * empresa. Dos peticiones con la misma clave nunca consumen dos folios.</li>
 * <li><b>Conservación del documento</b>: guarda el XML del DTE con su timbre
 * (TED) tal como se emitió, para enviarlo y para el PDF sin regenerarlo.</li>
 * </ul>
 */
public record DteEmission(
        UUID id,
        CompanyId companyId,
        String idempotencyKey,
        String requestHash,
        UUID invoiceId,
        int tipoDte,
        Long folio,
        Status status,
        String dteXml,
        String tedXml,
        DteExtras extras,
        Instant createdAt) {

    public enum Status {
        /** Reservada: la petición está en curso. */
        EMITIENDO,
        /** Folio asignado y XML con timbre generado. */
        EMITIDO
    }

    public DteEmission completed(UUID invoiceId, Long folio, String dteXml, String tedXml) {
        return new DteEmission(id, companyId, idempotencyKey, requestHash, invoiceId, tipoDte, folio,
                Status.EMITIDO, dteXml, tedXml, extras, createdAt);
    }
}
