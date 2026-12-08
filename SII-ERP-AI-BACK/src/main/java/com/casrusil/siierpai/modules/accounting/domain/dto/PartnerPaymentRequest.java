package com.casrusil.siierpai.modules.accounting.domain.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Pago (o cobro) de una factura: POST /accounting/ledger/partners/payments.
 *
 * @param invoiceId factura de la empresa de la sesión
 * @param fecha     fecha contable del pago (su período debe estar abierto)
 * @param monto     monto pagado, mayor que 0 y no mayor que el saldo de la factura
 * @param cuenta    BANCO o CAJA
 */
public record PartnerPaymentRequest(UUID invoiceId, LocalDate fecha, BigDecimal monto, String cuenta) {
}
