package com.casrusil.siierpai.modules.invoicing.domain.port.out;

import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;

import java.util.Optional;
import java.util.UUID;

/**
 * Registro de claves de idempotencia de la creación de documentos
 * ({@code POST /api/v1/invoices} con el encabezado {@code Idempotency-Key}).
 */
public interface InvoiceIdempotencyStore {

    /** Clave ya registrada: huella del contenido y documento creado (null si sigue en curso). */
    record Entry(String requestHash, UUID invoiceId) {
    }

    Optional<Entry> find(CompanyId companyId, String key);

    /**
     * Reserva la clave dentro de la transacción en curso. Una reserva
     * concurrente con la misma clave espera a que la primera termine y luego
     * falla con {@link KeyAlreadyReservedException}.
     *
     * @return identificador de la reserva
     */
    UUID reserve(CompanyId companyId, String key, String requestHash, int tipoDte);

    void complete(UUID reservationId, UUID invoiceId, Long folio);

    class KeyAlreadyReservedException extends RuntimeException {
        public KeyAlreadyReservedException(String key, Throwable cause) {
            super("Idempotency key already reserved: " + key, cause);
        }
    }
}
