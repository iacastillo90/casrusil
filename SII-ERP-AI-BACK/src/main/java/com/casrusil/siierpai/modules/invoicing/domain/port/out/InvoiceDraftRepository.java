package com.casrusil.siierpai.modules.invoicing.domain.port.out;

import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceDraft;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Borradores de factura (D12), siempre filtrados por empresa. */
public interface InvoiceDraftRepository {

    InvoiceDraft save(InvoiceDraft draft);

    Optional<InvoiceDraft> findByCompanyAndId(CompanyId companyId, UUID id);

    /** Igual que {@link #findByCompanyAndId} pero bloquea la fila hasta el fin de la transacción. */
    Optional<InvoiceDraft> findByCompanyAndIdForUpdate(CompanyId companyId, UUID id);

    Optional<InvoiceDraft> findByCompanyAndQuote(CompanyId companyId, UUID quoteId);

    /** Borradores de la empresa en ese estado, el más reciente primero. {@code null} = todos. */
    List<InvoiceDraft> findByCompany(CompanyId companyId, String status);
}
