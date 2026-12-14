package com.casrusil.siierpai.modules.compliance.application.port.out;

import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;

import java.time.LocalDate;
import java.util.List;

/**
 * Lectura acotada para las alertas de acuse de recibo (V5-02): solo las facturas de compra
 * reclamables de una empresa emitidas en una ventana de fechas, sin cargar el resto de sus
 * documentos ni sus líneas.
 */
public interface ClaimablePurchaseQuery {

    /**
     * Facturas de compra de la empresa que todavía admiten reclamo: tipo 33, 34, 43 o 46,
     * no pagadas, con emisión entre {@code from} y {@code to} (ambos inclusive), ordenadas
     * por fecha de emisión y luego por tipo y folio.
     */
    List<ClaimablePurchase> findUnpaidClaimablePurchases(CompanyId companyId, LocalDate from, LocalDate to);

    /** Los datos de la factura que usa el texto de la alerta. */
    record ClaimablePurchase(int typeCode, long folio, String issuerRut, String businessName, LocalDate date) {
    }
}
