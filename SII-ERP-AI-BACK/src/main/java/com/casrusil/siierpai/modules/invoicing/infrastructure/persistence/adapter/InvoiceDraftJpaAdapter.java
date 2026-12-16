package com.casrusil.siierpai.modules.invoicing.infrastructure.persistence.adapter;

import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceDraft;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceDraftRepository;
import com.casrusil.siierpai.modules.invoicing.infrastructure.persistence.entity.InvoiceDraftEntity;
import com.casrusil.siierpai.modules.invoicing.infrastructure.persistence.repository.InvoiceDraftJpaRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Component
public class InvoiceDraftJpaAdapter implements InvoiceDraftRepository {

    private final InvoiceDraftJpaRepository repository;

    public InvoiceDraftJpaAdapter(InvoiceDraftJpaRepository repository) {
        this.repository = repository;
    }

    @Override
    public InvoiceDraft save(InvoiceDraft draft) {
        return toDomain(repository.save(toEntity(draft)));
    }

    @Override
    public Optional<InvoiceDraft> findById(CompanyId companyId, UUID id) {
        return repository.findByIdAndCompanyId(id, companyId.value()).map(this::toDomain);
    }

    @Override
    public List<InvoiceDraft> findByCompany(CompanyId companyId) {
        return repository.findByCompanyIdOrderByCreatedAtDesc(companyId.value()).stream().map(this::toDomain).toList();
    }

    @Override
    public boolean existsBySource(CompanyId companyId, String sourceType, UUID sourceId) {
        return repository.existsByCompanyIdAndSourceTypeAndSourceId(companyId.value(), sourceType, sourceId);
    }

    private InvoiceDraftEntity toEntity(InvoiceDraft d) {
        return new InvoiceDraftEntity(d.getId(), d.getCompanyId().value(), d.getSourceType(), d.getSourceId(),
                d.getCreatedAt(), d.getReceiverRut(), d.getReceiverName(), d.getStatus().name(),
                d.getLines().stream()
                        .map(l -> new InvoiceDraftEntity.LineEmbeddable(l.description(), l.quantity(), l.unitPrice()))
                        .toList(),
                d.getIssuedInvoiceId());
    }

    private InvoiceDraft toDomain(InvoiceDraftEntity e) {
        return new InvoiceDraft(e.getId(), new CompanyId(e.getCompanyId()), e.getSourceType(), e.getSourceId(),
                e.getCreatedAt(), e.getReceiverRut(), e.getReceiverName(),
                e.getLines().stream()
                        .map(l -> new InvoiceDraft.Line(l.getDescription(), l.getQuantity(), l.getUnitPrice()))
                        .toList(),
                InvoiceDraft.Status.valueOf(e.getStatus()),
                e.getIssuedInvoiceId());
    }
}
