package com.casrusil.siierpai.modules.procurement.domain.model;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Línea de una orden de compra.
 *
 * <p>{@code productId} es el id del producto del inventario
 * ({@code inv_products.id}); una línea sin producto (un servicio, un insumo que
 * no se inventaría) no mueve stock al recibirse. El precio unitario es neto.</p>
 */
public class PurchaseOrderLine {
    private UUID id;
    private Long productId;
    private String description;
    private BigDecimal quantity;
    private BigDecimal unitPrice;
    private BigDecimal totalAmount;

    public PurchaseOrderLine(UUID id, Long productId, String description, BigDecimal quantity, BigDecimal unitPrice) {
        this.id = id;
        this.productId = productId;
        this.description = description;
        this.quantity = quantity;
        this.unitPrice = unitPrice;
        this.totalAmount = quantity != null && unitPrice != null ? quantity.multiply(unitPrice) : BigDecimal.ZERO;
    }

    public UUID getId() { return id; }
    public Long getProductId() { return productId; }
    public String getDescription() { return description; }
    public BigDecimal getQuantity() { return quantity; }
    public BigDecimal getUnitPrice() { return unitPrice; }
    public BigDecimal getTotalAmount() { return totalAmount; }
}
