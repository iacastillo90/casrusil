package com.casrusil.siierpai.modules.procurement.infrastructure.adapter.in.rest;

import jakarta.validation.Valid;

import com.casrusil.siierpai.modules.procurement.domain.model.PurchaseOrder;
import com.casrusil.siierpai.modules.procurement.domain.model.PurchaseOrderLine;
import com.casrusil.siierpai.modules.procurement.domain.port.in.PurchaseOrderUseCase;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import com.casrusil.siierpai.modules.inventory.domain.model.Product;
import com.casrusil.siierpai.modules.inventory.domain.port.ProductRepositoryPort;
import com.casrusil.siierpai.shared.domain.exception.UnprocessableEntityException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/procurement/orders")
@PreAuthorize("hasAnyRole('ADMIN','OPERATIONS')")
public class PurchaseOrderController {

    private final PurchaseOrderUseCase purchaseOrderUseCase;
    private final ProductRepositoryPort productRepository;

    public PurchaseOrderController(PurchaseOrderUseCase purchaseOrderUseCase,
            ProductRepositoryPort productRepository) {
        this.purchaseOrderUseCase = purchaseOrderUseCase;
        this.productRepository = productRepository;
    }

    @GetMapping
    public ResponseEntity<List<PurchaseOrder>> getPurchaseOrders() {
        CompanyId companyId = CompanyContext.requireCompanyId();
        return ResponseEntity.ok(purchaseOrderUseCase.getPurchaseOrdersByCompany(companyId));
    }

    @GetMapping("/{id}")
    public ResponseEntity<PurchaseOrder> getPurchaseOrder(@PathVariable UUID id) {
        return ResponseEntity.ok(purchaseOrderUseCase.getPurchaseOrder(id));
    }

    @PostMapping
    public ResponseEntity<PurchaseOrder> createPurchaseOrder(@Valid @RequestBody CreatePurchaseOrderRequest request) {
        CompanyId companyId = CompanyContext.requireCompanyId();
        if (request.lines() == null || request.lines().isEmpty()) {
            throw new UnprocessableEntityException("La orden debe tener al menos una línea");
        }

        List<PurchaseOrderLine> lines = request.lines().stream()
                .map(l -> new PurchaseOrderLine(UUID.randomUUID(), resolveProduct(companyId, l), l.description(),
                        l.quantity(), l.unitPrice()))
                .collect(Collectors.toList());

        PurchaseOrder po = purchaseOrderUseCase.createPurchaseOrder(
                companyId,
                request.supplierRut(),
                request.supplierName(),
                request.expectedDeliveryDate(),
                lines
        );

        return ResponseEntity.ok(po);
    }

    @PostMapping("/{id}/sent")
    public ResponseEntity<PurchaseOrder> markAsSent(@PathVariable UUID id) {
        return ResponseEntity.ok(purchaseOrderUseCase.markAsSent(id));
    }

    /**
     * Recibe la orden: entra el stock de las líneas con producto y nace la
     * cuenta por pagar (Facturas por recibir). Una orden ya recibida responde 409.
     */
    @PostMapping("/{id}/received")
    public ResponseEntity<PurchaseOrder> markAsReceived(@PathVariable UUID id) {
        return ResponseEntity.ok(purchaseOrderUseCase.markAsReceived(id));
    }

    public record CreatePurchaseOrderRequest(
            String supplierRut,
            String supplierName,
            LocalDate expectedDeliveryDate,
            List<CreatePurchaseOrderLineRequest> lines
    ) {}

    /**
     * Id del producto del inventario (número o texto) o, si no, su SKU. Una
     * línea sin producto no mueve stock al recibirse.
     */
    private Long resolveProduct(CompanyId companyId, CreatePurchaseOrderLineRequest line) {
        String ref = line.productId() != null && !line.productId().isBlank() ? line.productId().trim()
                : (line.sku() != null && !line.sku().isBlank() ? line.sku().trim() : null);
        if (ref == null) {
            return null;
        }
        String company = companyId.value().toString();
        if (ref.matches("\\d{1,18}")) {
            Long id = Long.valueOf(ref);
            if (productRepository.findByIdAndCompanyId(id, company).isPresent()) {
                return id;
            }
        }
        return productRepository.findBySkuAndCompanyId(ref, company)
                .map(Product::getId)
                .orElseThrow(() -> new UnprocessableEntityException(
                        "El producto '" + ref + "' no existe en el inventario"));
    }

    public record CreatePurchaseOrderLineRequest(
            String productId,
            String sku,
            String description,
            BigDecimal quantity,
            BigDecimal unitPrice
    ) {}
}
