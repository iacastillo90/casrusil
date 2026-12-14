package com.casrusil.siierpai.modules.invoicing.domain.model;

import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Documento que no se pudo registrar en un proceso automático (B06), por ejemplo un
 * folio del RCV que el SII informó y que no se pudo guardar como factura.
 *
 * <p>Antes el error solo quedaba en el log del servidor; ahora queda guardado por
 * empresa, se lista en {@code GET /api/v1/invoices/processing-errors} y aparece en las
 * alertas de auditoría hasta que se resuelve (a mano o porque una sincronización
 * posterior registró el mismo documento).</p>
 *
 * @param source    proceso que falló, p. ej. {@link #SOURCE_RCV_SYNC}
 * @param reference documento afectado, legible para el usuario (p. ej. "Tipo 33 folio 101 de 76.123.456-7")
 * @param errorCode código estable para el front
 * @param message   motivo en español, sin detalles internos
 */
public record InvoiceProcessingError(
        UUID id,
        CompanyId companyId,
        String source,
        String reference,
        String errorCode,
        String message,
        Instant occurredAt,
        Instant resolvedAt) {

    /** Sincronización del Registro de Compras y Ventas del SII. */
    public static final String SOURCE_RCV_SYNC = "RCV_SYNC";

    public InvoiceProcessingError {
        Objects.requireNonNull(companyId, "companyId");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(reference, "reference");
        Objects.requireNonNull(errorCode, "errorCode");
        Objects.requireNonNull(message, "message");
        Objects.requireNonNull(occurredAt, "occurredAt");
    }

    public static InvoiceProcessingError open(CompanyId companyId, String source, String reference,
            String errorCode, String message, Instant occurredAt) {
        return new InvoiceProcessingError(UUID.randomUUID(), companyId, source, reference, errorCode, message,
                occurredAt, null);
    }

    public boolean isResolved() {
        return resolvedAt != null;
    }
}
