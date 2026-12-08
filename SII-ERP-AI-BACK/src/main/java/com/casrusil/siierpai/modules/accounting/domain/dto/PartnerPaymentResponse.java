package com.casrusil.siierpai.modules.accounting.domain.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Resultado de registrar un pago: asiento creado y saldo que queda en la factura. */
public record PartnerPaymentResponse(
        UUID entryId,
        UUID invoiceId,
        LocalDate fecha,
        BigDecimal monto,
        String cuenta,
        BigDecimal saldoAnterior,
        BigDecimal saldoPendiente,
        /** PAID si el saldo quedó en 0; si no, PENDING. */
        String estadoFactura) {
}
