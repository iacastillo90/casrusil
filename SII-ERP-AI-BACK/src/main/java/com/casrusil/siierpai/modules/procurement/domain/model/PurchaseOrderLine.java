package com.casrusil.siierpai.modules.procurement.domain.model;

import java.math.BigDecimal;
import java.util.UUID;

public class PurchaseOrderLine {
    private UUID id;
    private UUID productId;
    private String description;
    private BigDecimal quantity;
    private BigDecimal unitPrice;
    private BigDecimal totalAmount;
    /** Producto del inventario (id numérico) que entra a bodega al recibir la orden; opcional para servicios. */
    private Long inventoryProductId;

    public PurchaseOrderLine(UUID id, UUID productId, String description, BigDecimal quantity, BigDecimal unitPrice) {
        this(id, productId, description, quantity, unitPrice, null);
    }

    public PurchaseOrderLine(UUID id, UUID productId, String description, BigDecimal quantity, BigDecimal unitPrice,
            Long inventoryProductId) {
        if (quantity == null || quantity.signum() <= 0) {
            throw new IllegalArgumentException("La cantidad de cada línea debe ser mayor que cero");
        }
        if (unitPrice == null || unitPrice.signum() < 0) {
            throw new IllegalArgumentException("El precio unitario no puede ser negativo");
        }
        this.inventoryProductId = inventoryProductId;
        this.id = id;
        this.productId = productId;
        this.description = description;
        this.quantity = quantity;
        this.unitPrice = unitPrice;
        this.totalAmount = quantity.multiply(unitPrice);
    }

    public UUID getId() { return id; }
    public UUID getProductId() { return productId; }
    public String getDescription() { return description; }
    public BigDecimal getQuantity() { return quantity; }
    public BigDecimal getUnitPrice() { return unitPrice; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public Long getInventoryProductId() { return inventoryProductId; }
}
