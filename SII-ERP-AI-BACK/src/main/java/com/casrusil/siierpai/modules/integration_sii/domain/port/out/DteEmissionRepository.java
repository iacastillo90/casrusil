package com.casrusil.siierpai.modules.integration_sii.domain.port.out;

import com.casrusil.siierpai.modules.integration_sii.domain.model.DteEmission;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;

import java.util.Optional;
import java.util.UUID;

/**
 * Persistencia de las emisiones de DTE.
 */
public interface DteEmissionRepository {

    /**
     * Inserta la reserva y la escribe de inmediato en la base. Si ya existe
     * una emisión con la misma clave para la empresa, lanza
     * {@link DuplicateIdempotencyKeyException}. Con PostgreSQL, una segunda
     * inserción concurrente con la misma clave espera a que la primera
     * transacción termine, por lo que nunca avanzan dos a la vez.
     */
    DteEmission insertReservation(DteEmission emission);

    DteEmission save(DteEmission emission);

    Optional<DteEmission> findById(UUID id);

    Optional<DteEmission> findByKey(CompanyId companyId, String idempotencyKey);

    Optional<DteEmission> findByInvoiceId(CompanyId companyId, UUID invoiceId);

    /** Clave de idempotencia repetida para la misma empresa. */
    class DuplicateIdempotencyKeyException extends RuntimeException {
        public DuplicateIdempotencyKeyException(String key, Throwable cause) {
            super("Idempotency key already used: " + key, cause);
        }
    }
}
