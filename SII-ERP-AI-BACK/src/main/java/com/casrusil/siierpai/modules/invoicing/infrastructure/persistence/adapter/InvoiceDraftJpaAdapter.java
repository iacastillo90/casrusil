package com.casrusil.siierpai.modules.invoicing.infrastructure.persistence.adapter;

import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceDraft;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceDraftLine;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceDraftRepository;
import com.casrusil.siierpai.modules.invoicing.infrastructure.persistence.entity.InvoiceDraftEntity;
import com.casrusil.siierpai.modules.invoicing.infrastructure.persistence.entity.InvoiceDraftLineEntity;
import com.casrusil.siierpai.modules.invoicing.infrastructure.persistence.repository.InvoiceDraftJpaRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Component
public class InvoiceDraftJpaAdapter implements InvoiceDraftRepository {

    private final InvoiceDraftJpaRepository jpa;

    public InvoiceDraftJpaAdapter(InvoiceDraftJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public InvoiceDraft save(InvoiceDraft draft) {
        InvoiceDraftEntity entity = jpa.findById(draft.getId()).orElse(null);
        if (entity == null) {
            entity = toNewEntity(draft);
        } else {
            entity.updateState(draft.getStatus(), draft.getInvoiceId(), draft.getEmittedAt());
        }
        return toDomain(jpa.save(entity));
    }

    @Override
    public Optional<InvoiceDraft> findByCompanyAndId(CompanyId companyId, UUID id) {
        return jpa.findByCompanyIdAndId(companyId.value(), id).map(this::toDomain);
    }

    @Override
    public Optional<InvoiceDraft> findByCompanyAndIdForUpdate(CompanyId companyId, UUID id) {
        return jpa.findForUpdate(companyId.value(), id).map(this::toDomain);
    }

    @Override
    public Optional<InvoiceDraft> findByCompanyAndQuote(CompanyId companyId, UUID quoteId) {
        return jpa.findByCompanyIdAndQuoteId(companyId.value(), quoteId).map(this::toDomain);
    }

    @Override
    public List<InvoiceDraft> findByCompany(CompanyId companyId, String status) {
        List<InvoiceDraftEntity> rows = status == null
                ? jpa.findByCompanyIdOrderByCreatedAtDesc(companyId.value())
                : jpa.findByCompanyIdAndStatusOrderByCreatedAtDesc(companyId.value(), status);
        return rows.stream().map(this::toDomain).toList();
    }

    private InvoiceDraftEntity toNewEntity(InvoiceDraft d) {
        InvoiceDraftEntity entity = new InvoiceDraftEntity(d.getId(), d.getCompanyId().value(), d.getQuoteId(),
                d.getType().getCode(), d.getReceiverRut(), d.getReceiverName(), d.getNetAmount(),
                d.getExemptAmount(), d.getTaxAmount(), d.getTotalAmount(), d.getStatus(), d.getInvoiceId(),
                d.getCreatedAt(), d.getEmittedAt());
        for (InvoiceDraftLine line : d.getLines()) {
            entity.getLines().add(new InvoiceDraftLineEntity(UUID.randomUUID(), entity, line.lineNumber(),
                    line.description(), line.quantity(), line.unitPrice(), line.amount(), line.exempt()));
        }
        return entity;
    }

    private InvoiceDraft toDomain(InvoiceDraftEntity e) {
        List<InvoiceDraftLine> lines = e.getLines().stream()
                .map(l -> new InvoiceDraftLine(l.getLineNumber(), l.getDescription(), l.getQuantity(),
                        l.getUnitPrice(), l.getAmount(), l.isExempt()))
                .toList();
        return new InvoiceDraft(e.getId(), CompanyId.of(e.getCompanyId()), e.getQuoteId(),
                InvoiceType.fromCode(e.getTipoDte()), e.getReceiverRut(), e.getReceiverName(), e.getNetAmount(),
                e.getExemptAmount(), e.getTaxAmount(), e.getTotalAmount(), lines, e.getStatus(), e.getInvoiceId(),
                e.getCreatedAt(), e.getEmittedAt());
    }
}
