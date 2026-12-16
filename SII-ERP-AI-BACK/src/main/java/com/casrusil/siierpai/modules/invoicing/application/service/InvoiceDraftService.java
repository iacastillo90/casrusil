package com.casrusil.siierpai.modules.invoicing.application.service;

import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceDraft;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceDraftRepository;
import com.casrusil.siierpai.shared.domain.exception.ResourceNotFoundException;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/** Borradores de factura: se crean desde otros módulos, se revisan y se emiten aparte. */
@Service
public class InvoiceDraftService {

    private final InvoiceDraftRepository repository;

    public InvoiceDraftService(InvoiceDraftRepository repository) {
        this.repository = repository;
    }

    /** Crea el borrador una sola vez por documento de origen (por ejemplo, una cotización). */
    @Transactional
    public InvoiceDraft createFromSource(CompanyId companyId, String sourceType, UUID sourceId,
            String receiverRut, String receiverName, List<InvoiceDraft.Line> lines) {
        if (sourceId != null && repository.existsBySource(companyId, sourceType, sourceId)) {
            return null;
        }
        return repository.save(InvoiceDraft.fromSource(companyId, sourceType, sourceId, receiverRut, receiverName,
                lines));
    }

    public List<InvoiceDraft> list(CompanyId companyId) {
        return repository.findByCompany(companyId);
    }

    public InvoiceDraft get(CompanyId companyId, UUID id) {
        return repository.findById(companyId, id)
                .orElseThrow(() -> new ResourceNotFoundException("Borrador de factura no encontrado"));
    }

    @Transactional
    public InvoiceDraft update(CompanyId companyId, UUID id, String receiverRut, String receiverName,
            List<InvoiceDraft.Line> lines) {
        InvoiceDraft draft = get(companyId, id);
        draft.update(receiverRut, receiverName, lines);
        return repository.save(draft);
    }

    /** Falla con 409 si el borrador ya se emitió o se descartó. */
    public InvoiceDraft requireIssuable(CompanyId companyId, UUID id) {
        InvoiceDraft draft = get(companyId, id);
        draft.requireDraft();
        return draft;
    }

    @Transactional
    public InvoiceDraft markIssued(CompanyId companyId, UUID id, UUID invoiceId) {
        InvoiceDraft draft = get(companyId, id);
        draft.markIssued(invoiceId);
        return repository.save(draft);
    }

    @Transactional
    public InvoiceDraft discard(CompanyId companyId, UUID id) {
        InvoiceDraft draft = get(companyId, id);
        draft.discard();
        return repository.save(draft);
    }
}
