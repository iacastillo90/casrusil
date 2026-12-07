package com.casrusil.siierpai.modules.integration_sii.infrastructure.adapter.in.rest.dto;

import com.casrusil.siierpai.modules.integration_sii.application.service.DteEmissionService;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Respuesta de la emisión. {@code replayed=true} indica que la clave ya se
 * había usado y se devolvió el mismo documento, sin consumir folio.
 */
public record DteEmissionResponse(
        UUID invoiceId,
        int tipoDte,
        Long folio,
        LocalDate fechaEmision,
        BigDecimal montoNeto,
        BigDecimal montoExento,
        BigDecimal montoIva,
        BigDecimal montoTotal,
        String estadoSii,
        boolean replayed,
        String xmlUrl,
        String pdfUrl) {

    public static DteEmissionResponse from(DteEmissionService.EmissionResult result) {
        Invoice invoice = result.invoice();
        String base = "/api/v1/sii/dte/" + invoice.getId();
        return new DteEmissionResponse(invoice.getId(), invoice.getType().getCode(), invoice.getFolio(),
                invoice.getDate(), invoice.getNetAmount(), result.emission().extras().montoExento(),
                invoice.getTaxAmount(), invoice.getTotalAmount(), invoice.getDteStatus(), result.replayed(),
                base + "/xml", base + "/pdf");
    }
}
