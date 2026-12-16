package com.casrusil.siierpai.modules.invoicing.domain.port.out;

import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceDraft;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InvoiceDraftRepository {

    InvoiceDraft save(InvoiceDraft draft);

    Optional<InvoiceDraft> findById(CompanyId companyId, UUID id);

    List<InvoiceDraft> findByCompany(CompanyId companyId);

    boolean existsBySource(CompanyId companyId, String sourceType, UUID sourceId);
}
