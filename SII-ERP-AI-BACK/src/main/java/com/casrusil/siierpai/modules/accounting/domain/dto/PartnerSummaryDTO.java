package com.casrusil.siierpai.modules.accounting.domain.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Summary of financial status for a partner (Customer/Supplier).
 * Optimized for Partner Ledger view.
 */
public record PartnerSummaryDTO(
        String rut,
        String name,
        BigDecimal totalDebt, // Saldo según asientos (cliente: nos debe; proveedor: le debemos)
        BigDecimal overdueDebt, // Parte del saldo con vencimiento anterior a hoy
        int pendingInvoices, // Documentos con saldo pendiente
        LocalDate lastMovement,
        String partnerType, // CUSTOMER | SUPPLIER
        LocalDate nextDueDate) { // Próximo vencimiento no vencido (null si no hay)
}
