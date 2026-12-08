package com.casrusil.siierpai.modules.procurement.application.service;

import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.EntryType;
import com.casrusil.siierpai.modules.accounting.domain.service.AccountingEntryBuilder;
import com.casrusil.siierpai.modules.inventory.application.accounting.OperationalEntryRecorder;
import com.casrusil.siierpai.modules.inventory.application.service.InventoryUseCase;
import com.casrusil.siierpai.modules.inventory.domain.dto.StockMovementRequest;
import com.casrusil.siierpai.modules.inventory.domain.model.MovementType;
import com.casrusil.siierpai.modules.inventory.domain.port.ProductRepositoryPort;
import com.casrusil.siierpai.modules.procurement.domain.model.PurchaseOrder;
import com.casrusil.siierpai.modules.procurement.domain.model.PurchaseOrderLine;
import com.casrusil.siierpai.modules.procurement.domain.port.in.PurchaseOrderUseCase;
import com.casrusil.siierpai.modules.procurement.domain.port.out.PurchaseOrderRepository;
import com.casrusil.siierpai.shared.domain.exception.UnprocessableEntityException;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.context.TenantGuard;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Órdenes de compra (ronda P4, B16).
 *
 * <p>Recibir una orden es <b>una sola transacción</b>: entra el stock de cada
 * línea con producto (al precio neto de la orden, que recalcula el costo medio)
 * y nace la cuenta por pagar al proveedor (asiento Mercaderías / Facturas por
 * recibir). Si algo falla, la orden sigue enviada y no se movió nada.</p>
 */
@Service
public class PurchaseOrderServiceImpl implements PurchaseOrderUseCase {

    private static final Logger log = LoggerFactory.getLogger(PurchaseOrderServiceImpl.class);

    public static final String REFERENCE_TYPE = "PURCHASE_ORDER";

    private final PurchaseOrderRepository purchaseOrderRepository;
    private final ProductRepositoryPort productRepository;
    private final InventoryUseCase inventoryUseCase;
    private final OperationalEntryRecorder entryRecorder;

    public PurchaseOrderServiceImpl(PurchaseOrderRepository purchaseOrderRepository,
            ProductRepositoryPort productRepository,
            InventoryUseCase inventoryUseCase,
            OperationalEntryRecorder entryRecorder) {
        this.purchaseOrderRepository = purchaseOrderRepository;
        this.productRepository = productRepository;
        this.inventoryUseCase = inventoryUseCase;
        this.entryRecorder = entryRecorder;
    }

    @Override
    @Transactional
    public PurchaseOrder createPurchaseOrder(CompanyId companyId, String supplierRut, String supplierName,
                                             LocalDate expectedDeliveryDate, List<PurchaseOrderLine> lines) {
        validate(companyId, supplierRut, supplierName, lines);
        PurchaseOrder po = PurchaseOrder.create(companyId, supplierRut.trim(), supplierName.trim(),
                expectedDeliveryDate, lines);
        return purchaseOrderRepository.save(po);
    }

    private void validate(CompanyId companyId, String supplierRut, String supplierName,
            List<PurchaseOrderLine> lines) {
        List<String> errors = new ArrayList<>();
        if (supplierRut == null || supplierRut.isBlank()) {
            errors.add("el RUT del proveedor es obligatorio");
        }
        if (supplierName == null || supplierName.isBlank()) {
            errors.add("el nombre del proveedor es obligatorio");
        }
        if (lines == null || lines.isEmpty()) {
            errors.add("la orden debe tener al menos una línea");
        } else {
            String company = companyId.value().toString();
            for (int i = 0; i < lines.size(); i++) {
                PurchaseOrderLine line = lines.get(i);
                String prefix = "línea " + (i + 1) + ": ";
                if (line.getQuantity() == null || line.getQuantity().signum() <= 0) {
                    errors.add(prefix + "la cantidad debe ser mayor que cero");
                }
                if (line.getUnitPrice() == null || line.getUnitPrice().signum() < 0) {
                    errors.add(prefix + "el precio unitario no puede ser negativo");
                }
                if (line.getProductId() != null
                        && productRepository.findByIdAndCompanyId(line.getProductId(), company).isEmpty()) {
                    errors.add(prefix + "el producto " + line.getProductId() + " no existe en el inventario");
                }
                if (line.getProductId() == null && (line.getDescription() == null || line.getDescription().isBlank())) {
                    errors.add(prefix + "indica el producto o una descripción");
                }
            }
        }
        if (!errors.isEmpty()) {
            throw new UnprocessableEntityException("No se puede crear la orden de compra: " + String.join("; ", errors));
        }
    }

    @Override
    public PurchaseOrder getPurchaseOrder(UUID id) {
        return TenantGuard.requireOwned(purchaseOrderRepository.findById(id),
                PurchaseOrder::getCompanyId, "Orden de compra");
    }

    @Override
    public List<PurchaseOrder> getPurchaseOrdersByCompany(CompanyId companyId) {
        return purchaseOrderRepository.findByCompanyId(companyId);
    }

    @Override
    @Transactional
    public PurchaseOrder markAsSent(UUID id) {
        PurchaseOrder po = getPurchaseOrder(id);
        po.markAsSent();
        return purchaseOrderRepository.save(po);
    }

    @Override
    @Transactional
    public PurchaseOrder markAsReceived(UUID id) {
        PurchaseOrder po = getPurchaseOrder(id);
        if (!po.canBeReceived()) {
            // Recibir dos veces duplicaría el stock y la deuda.
            throw new IllegalStateException("La orden está en estado " + po.getStatus()
                    + ": solo se recibe una orden enviada, y una sola vez");
        }
        LocalDateTime receivedAt = LocalDateTime.now();
        String company = po.getCompanyId().value().toString();
        String reference = "OC " + po.getId();

        BigDecimal stocked = BigDecimal.ZERO;
        BigDecimal unclassified = BigDecimal.ZERO;
        for (PurchaseOrderLine line : po.getLines()) {
            if (line.getProductId() == null) {
                unclassified = unclassified.add(line.getTotalAmount());
                continue;
            }
            inventoryUseCase.registerMovement(line.getProductId(), StockMovementRequest.builder()
                    .type(MovementType.IN)
                    .quantity(line.getQuantity())
                    .unitCost(line.getUnitPrice())
                    .movementDate(receivedAt)
                    .referenceDocument(truncate(reference, 100))
                    .description(truncate("Recepción OC — " + po.getSupplierName(), 500))
                    .build(), company);
            stocked = stocked.add(line.getTotalAmount());
        }

        UUID entryId = null;
        stocked = stocked.setScale(0, RoundingMode.HALF_UP);
        unclassified = unclassified.setScale(0, RoundingMode.HALF_UP);
        BigDecimal total = stocked.add(unclassified);
        if (total.signum() > 0) {
            AccountingEntryBuilder builder = new AccountingEntryBuilder();
            if (stocked.signum() > 0) {
                builder.addLine(OperationalEntryRecorder.MERCADERIAS, "Mercaderías", stocked, BigDecimal.ZERO);
            }
            if (unclassified.signum() > 0) {
                builder.addLine(OperationalEntryRecorder.EXISTENCIAS_POR_CLASIFICAR, "Existencias por Clasificar",
                        unclassified, BigDecimal.ZERO);
            }
            builder.addLine(OperationalEntryRecorder.FACTURAS_POR_RECIBIR, "Facturas por Recibir", BigDecimal.ZERO,
                    total);
            AccountingEntry entry = entryRecorder.record(new AccountingEntry(
                    null,
                    po.getCompanyId(),
                    receivedAt.toLocalDate(),
                    truncate("Recepción orden de compra — " + po.getSupplierName(), 255),
                    po.getId().toString(),
                    REFERENCE_TYPE,
                    po.getSupplierRut(),
                    po.getSupplierName(),
                    "OC",
                    po.getId().toString().substring(0, 8),
                    "POSTED",
                    builder.build(),
                    // NORMAL, no PURCHASE: no es un documento tributario y el F29
                    // no debe contarlo como compra (eso lo hace la factura).
                    EntryType.NORMAL,
                    po.getId()));
            entryId = entry.getId();
        }

        po.markAsReceived(receivedAt, entryId);
        PurchaseOrder saved = purchaseOrderRepository.save(po);
        log.info("OC {} recibida: stock {} y por clasificar {} (asiento {})", po.getId(), stocked, unclassified,
                entryId);
        return saved;
    }

    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }
}
