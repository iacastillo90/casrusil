package com.casrusil.siierpai.modules.b2b.domain.model;

import java.math.BigDecimal;

/**
 * Línea de un pedido B2B. El precio unitario es el precio neto de venta del catálogo de la
 * empresa al momento de pedir (no lo decide quien pide); se guarda como copia histórica.
 */
public record CustomerOrderItem(Long productId, String sku, String productName, int quantity, BigDecimal unitPrice) {

    public CustomerOrderItem {
        if (productName == null || productName.isBlank()) {
            throw new IllegalArgumentException("productName is required");
        }
        if (quantity <= 0) {
            throw new IllegalArgumentException("quantity must be greater than zero");
        }
        if (unitPrice == null || unitPrice.signum() < 0) {
            throw new IllegalArgumentException("unitPrice must be zero or positive");
        }
    }

    /** Neto de la línea (cantidad × precio unitario neto). */
    public BigDecimal subtotal() {
        return unitPrice.multiply(BigDecimal.valueOf(quantity));
    }
}
