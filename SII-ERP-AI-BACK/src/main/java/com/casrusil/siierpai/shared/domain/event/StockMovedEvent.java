package com.casrusil.siierpai.shared.domain.event;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Movimiento de bodega ya guardado. En las salidas (OUT) el costo es el costo promedio ponderado
 * del producto, y la contabilidad lo usa para el asiento de costo de ventas.
 */
public record StockMovedEvent(
        String companyId,
        Long productId,
        String movementType, // IN, OUT, ADJUSTMENT
        BigDecimal quantity,
        BigDecimal unitPrice,
        BigDecimal totalAmount,
        LocalDateTime movementDate,
        Long movementId,
        String referenceDocument,
        String productName
) {
    public StockMovedEvent(String companyId, Long productId, String movementType, BigDecimal quantity,
            BigDecimal unitPrice, BigDecimal totalAmount, LocalDateTime movementDate) {
        this(companyId, productId, movementType, quantity, unitPrice, totalAmount, movementDate, null, null, null);
    }
}
