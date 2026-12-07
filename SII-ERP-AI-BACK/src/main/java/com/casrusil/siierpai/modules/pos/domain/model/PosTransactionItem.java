package com.casrusil.siierpai.modules.pos.domain.model;

import java.math.BigDecimal;
import java.util.UUID;

public class PosTransactionItem {
    private UUID id;
    private String productId;
    private String productName;
    private BigDecimal quantity;
    private BigDecimal unitPrice;
    private BigDecimal subtotal;

    public PosTransactionItem(UUID id, String productId, String productName, BigDecimal quantity, BigDecimal unitPrice) {
        this.id = id;
        this.productId = productId;
        this.productName = productName;
        this.quantity = quantity;
        this.unitPrice = unitPrice;
        // Sin precio (el servicio usa el precio de venta del producto) o sin
        // cantidad (el servicio la rechaza) el subtotal queda en 0.
        this.subtotal = quantity != null && unitPrice != null ? quantity.multiply(unitPrice) : BigDecimal.ZERO;
    }

    public UUID getId() { return id; }
    public String getProductId() { return productId; }
    public String getProductName() { return productName; }
    public BigDecimal getQuantity() { return quantity; }
    public BigDecimal getUnitPrice() { return unitPrice; }
    public BigDecimal getSubtotal() { return subtotal; }
}
