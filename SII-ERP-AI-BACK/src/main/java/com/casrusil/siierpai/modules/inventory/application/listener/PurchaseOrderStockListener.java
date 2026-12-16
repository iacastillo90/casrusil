package com.casrusil.siierpai.modules.inventory.application.listener;

import com.casrusil.siierpai.modules.inventory.application.service.InventoryUseCase;
import com.casrusil.siierpai.modules.inventory.domain.dto.StockMovementRequest;
import com.casrusil.siierpai.modules.inventory.domain.model.MovementType;
import com.casrusil.siierpai.modules.procurement.domain.event.PurchaseOrderReceivedEvent;
import com.casrusil.siierpai.modules.procurement.domain.model.PurchaseOrder;
import com.casrusil.siierpai.modules.procurement.domain.model.PurchaseOrderLine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * Entrada a bodega al recibir una orden de compra. Cada línea con producto de inventario genera un
 * movimiento IN al costo de la orden, que actualiza el costo promedio ponderado. Las líneas sin
 * producto (servicios, gastos) no mueven stock.
 */
@Component
public class PurchaseOrderStockListener {

    private static final Logger log = LoggerFactory.getLogger(PurchaseOrderStockListener.class);

    private final InventoryUseCase inventoryUseCase;

    public PurchaseOrderStockListener(InventoryUseCase inventoryUseCase) {
        this.inventoryUseCase = inventoryUseCase;
    }

    @EventListener
    public void onPurchaseOrderReceived(PurchaseOrderReceivedEvent event) {
        PurchaseOrder order = event.getPurchaseOrder();
        String companyId = order.getCompanyId().value().toString();
        String reference = "OC-" + order.getId().toString().substring(0, 8);
        int moved = 0;
        for (PurchaseOrderLine line : order.getLines()) {
            if (line.getInventoryProductId() == null) {
                continue;
            }
            inventoryUseCase.registerMovement(line.getInventoryProductId(), StockMovementRequest.builder()
                    .productId(line.getInventoryProductId())
                    .type(MovementType.IN)
                    .quantity(line.getQuantity())
                    .unitCost(line.getUnitPrice())
                    .movementDate(LocalDateTime.now())
                    .referenceDocument(reference)
                    .description("Recepción orden de compra " + order.getSupplierName())
                    .build(), companyId);
            moved++;
        }
        log.info("Orden de compra {} recibida: {} líneas entraron a bodega", order.getId(), moved);
    }
}
