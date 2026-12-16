package com.casrusil.siierpai.modules.pos.infrastructure.adapter.in.rest;

import jakarta.validation.Valid;

import com.casrusil.siierpai.modules.pos.domain.model.PosTransaction;
import com.casrusil.siierpai.modules.pos.domain.model.PosTransactionItem;
import com.casrusil.siierpai.modules.inventory.domain.model.Product;
import com.casrusil.siierpai.modules.inventory.domain.port.ProductRepositoryPort;
import com.casrusil.siierpai.modules.pos.domain.port.in.PosUseCase;
import com.casrusil.siierpai.shared.domain.exception.ResourceNotFoundException;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/pos")
@PreAuthorize("hasAnyRole('ADMIN','SALES')")
public class PosController {

    private final PosUseCase posUseCase;
    private final ProductRepositoryPort productRepository;

    public PosController(PosUseCase posUseCase, ProductRepositoryPort productRepository) {
        this.posUseCase = posUseCase;
        this.productRepository = productRepository;
    }

    /**
     * Busca un producto del inventario de la empresa por su SKU (lo que lee el lector de código de
     * barras) y lo devuelve como ítem de venta con cantidad 1 y su precio de venta.
     */
    @GetMapping("/products/search")
    public ResponseEntity<ProductItemResponse> searchProduct(@RequestParam String query) {
        String companyId = CompanyContext.requireCompanyId().getValue().toString();
        String sku = query == null ? "" : query.trim();
        if (sku.isEmpty()) {
            throw new IllegalArgumentException("Indica el SKU o código de barras del producto.");
        }
        Product product = productRepository.findBySkuAndCompanyId(sku, companyId)
                .orElseThrow(() -> new ResourceNotFoundException("No hay un producto con el código " + sku + "."));
        if (product.getSalePrice() == null || product.getSalePrice().signum() <= 0) {
            throw new IllegalStateException("El producto " + product.getName() + " no tiene precio de venta.");
        }
        return ResponseEntity.ok(new ProductItemResponse(String.valueOf(product.getId()), product.getName(),
                BigDecimal.ONE, product.getSalePrice(), product.getCurrentStock()));
    }

    public record ProductItemResponse(String productId, String productName, BigDecimal quantity,
            BigDecimal unitPrice, BigDecimal stock) {
    }

    @GetMapping("/transactions")
    public ResponseEntity<List<PosTransaction>> getTransactions() {
        CompanyId companyId = CompanyContext.requireCompanyId();
        return ResponseEntity.ok(posUseCase.getTransactionsByCompany(companyId));
    }

    @PostMapping("/transactions")
    public ResponseEntity<PosTransaction> registerSale(@Valid @RequestBody RegisterSaleRequest request) {
        CompanyId companyId = CompanyContext.requireCompanyId();
        
        List<PosTransactionItem> items = request.items().stream()
                .map(i -> new PosTransactionItem(UUID.randomUUID(), i.productId(), i.productName(), i.quantity(), i.unitPrice()))
                .collect(Collectors.toList());

        PosTransaction transaction = posUseCase.registerSale(companyId, request.posTerminalId(), request.cashierName(), request.paymentMethod(), items);
        return ResponseEntity.ok(transaction);
    }

    @PostMapping("/sync")
    public ResponseEntity<Void> syncPendingTransactions() {
        CompanyId companyId = CompanyContext.requireCompanyId();
        posUseCase.syncPendingTransactions(companyId);
        return ResponseEntity.ok().build();
    }

    public record RegisterSaleRequest(
            String posTerminalId,
            String cashierName,
            String paymentMethod,
            List<RegisterSaleItemRequest> items
    ) {}

    public record RegisterSaleItemRequest(
            String productId,
            String productName,
            BigDecimal quantity,
            BigDecimal unitPrice
    ) {}
}
