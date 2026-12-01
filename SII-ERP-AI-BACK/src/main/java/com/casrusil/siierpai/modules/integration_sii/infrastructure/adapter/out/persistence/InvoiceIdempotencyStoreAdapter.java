package com.casrusil.siierpai.modules.integration_sii.infrastructure.adapter.out.persistence;

import com.casrusil.siierpai.modules.integration_sii.domain.model.DteEmission;
import com.casrusil.siierpai.modules.integration_sii.domain.model.DteExtras;
import com.casrusil.siierpai.modules.integration_sii.domain.port.out.DteEmissionRepository;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceIdempotencyStore;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Claves de {@code POST /api/v1/invoices} guardadas en la misma tabla de
 * emisiones ({@code integration_sii.dte_emissions}), con el prefijo
 * {@code invoices:} para no chocar con las de {@code POST /api/v1/sii/dte/emit}.
 */
@Component
public class InvoiceIdempotencyStoreAdapter implements InvoiceIdempotencyStore {

    static final String PREFIX = "invoices:";

    private final DteEmissionRepository repository;

    public InvoiceIdempotencyStoreAdapter(DteEmissionRepository repository) {
        this.repository = repository;
    }

    @Override
    public Optional<Entry> find(CompanyId companyId, String key) {
        return repository.findByKey(companyId, PREFIX + key)
                .map(e -> new Entry(e.requestHash(), e.status() == DteEmission.Status.EMITIDO ? e.invoiceId() : null));
    }

    @Override
    public UUID reserve(CompanyId companyId, String key, String requestHash, int tipoDte) {
        try {
            return repository.insertReservation(new DteEmission(UUID.randomUUID(), companyId, PREFIX + key,
                    requestHash, null, tipoDte, null, DteEmission.Status.EMITIENDO, null, null, DteExtras.empty(),
                    Instant.now())).id();
        } catch (DteEmissionRepository.DuplicateIdempotencyKeyException e) {
            throw new KeyAlreadyReservedException(key, e);
        }
    }

    @Override
    public void complete(UUID reservationId, UUID invoiceId, Long folio) {
        repository.findById(reservationId).ifPresent(e -> repository.save(e.completed(invoiceId, folio, null, null)));
    }
}
