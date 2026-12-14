package com.casrusil.siierpai.modules.invoicing.domain.port.out;

import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceProcessingError;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Errores de procesos automáticos de facturación, por empresa (B06). */
public interface InvoiceProcessingErrorRepository {

    InvoiceProcessingError save(InvoiceProcessingError error);

    /** Errores sin resolver de la empresa, el más reciente primero. */
    List<InvoiceProcessingError> findOpenByCompany(CompanyId companyId);

    /** Marca resuelto un error de la empresa. Devuelve false si no existe en esa empresa o ya estaba resuelto. */
    boolean resolve(CompanyId companyId, UUID id, Instant resolvedAt);

    /** Marca resueltos los errores abiertos de un mismo documento (se registró después). */
    int resolveOpenByReference(CompanyId companyId, String source, String reference, Instant resolvedAt);
}
