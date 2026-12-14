package com.casrusil.siierpai.modules.invoicing.infrastructure.persistence.adapter;

import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceProcessingError;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceProcessingErrorRepository;
import com.casrusil.siierpai.modules.invoicing.infrastructure.persistence.entity.InvoiceProcessingErrorEntity;
import com.casrusil.siierpai.modules.invoicing.infrastructure.persistence.repository.InvoiceProcessingErrorJpaRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Component
public class InvoiceProcessingErrorJpaAdapter implements InvoiceProcessingErrorRepository {

    private final InvoiceProcessingErrorJpaRepository jpaRepository;

    public InvoiceProcessingErrorJpaAdapter(InvoiceProcessingErrorJpaRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
    }

    @Override
    public InvoiceProcessingError save(InvoiceProcessingError error) {
        return toDomain(jpaRepository.save(new InvoiceProcessingErrorEntity(error.id(), error.companyId().value(),
                error.source(), error.reference(), error.errorCode(), error.message(), error.occurredAt(),
                error.resolvedAt())));
    }

    @Override
    public List<InvoiceProcessingError> findOpenByCompany(CompanyId companyId) {
        return jpaRepository.findByCompanyIdAndResolvedAtIsNullOrderByOccurredAtDesc(companyId.value()).stream()
                .map(InvoiceProcessingErrorJpaAdapter::toDomain)
                .toList();
    }

    @Override
    @Transactional
    public boolean resolve(CompanyId companyId, UUID id, Instant resolvedAt) {
        return jpaRepository.resolve(companyId.value(), id, resolvedAt) > 0;
    }

    @Override
    @Transactional
    public int resolveOpenByReference(CompanyId companyId, String source, String reference, Instant resolvedAt) {
        return jpaRepository.resolveByReference(companyId.value(), source, reference, resolvedAt);
    }

    private static InvoiceProcessingError toDomain(InvoiceProcessingErrorEntity e) {
        return new InvoiceProcessingError(e.getId(), new CompanyId(e.getCompanyId()), e.getSource(),
                e.getReference(), e.getErrorCode(), e.getMessage(), e.getOccurredAt(), e.getResolvedAt());
    }
}
