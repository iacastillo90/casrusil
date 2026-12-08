package com.casrusil.siierpai.modules.pos.infrastructure.adapter.in.rest;

import jakarta.validation.Valid;

import com.casrusil.siierpai.modules.pos.domain.model.PosTransaction;
import com.casrusil.siierpai.modules.pos.domain.model.PosTransactionItem;
import com.casrusil.siierpai.modules.inventory.domain.model.Product;
import com.casrusil.siierpai.modules.inventory.domain.port.ProductRepositoryPort;
import com.casrusil.siierpai.modules.pos.domain.port.in.PosUseCase;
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
     * Busca un producto del inventario por código de barras/SKU o nombre.
     *
     * @param query SKU exacto o parte del nombre
     * @return ítem listo para agregar al carro del POS
     */
    @GetMapping("/products/search")
    public ResponseEntity<ProductSearchResponse> searchProduct(@RequestParam String query) {
        CompanyId companyId = CompanyContext.requireCompanyId();
        List<Product> products = productRepository.findAllByCompanyId(companyId.value().toString());

        return products.stream()
                .filter(p -> query.equalsIgnoreCase(p.getSku())
                        || (p.getName() != null && p.getName().toLowerCase().contains(query.toLowerCase())))
                .findFirst()
                .map(p -> ResponseEntity.ok(ProductSearchResponse.from(p)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    public record ProductSearchResponse(String productId, String productName, BigDecimal quantity,
            BigDecimal unitPrice, BigDecimal subtotal) {

        static ProductSearchResponse from(Product product) {
            BigDecimal price = product.getSalePrice() != null ? product.getSalePrice() : BigDecimal.ZERO;
            return new ProductSearchResponse(
                    String.valueOf(product.getId()),
                    product.getName(),
                    BigDecimal.ONE,
                    price,
                    price);
        }
    }

    @GetMapping("/transactions")
    public ResponseEntity<List<PosTransaction>> getTransactions() {
        CompanyId companyId = CompanyContext.requireCompanyId();
        return ResponseEntity.ok(posUseCase.getTransactionsByCompany(companyId));
    }

    /**
     * Registra una venta: descuenta stock, emite la boleta (DTE 39) y genera el
     * asiento en una sola transacción. Sin stock, sin CAF de boletas o sin
     * perfil de empresa responde 400/422 y no registra nada.
     */
    @PostMapping("/transactions")
    public ResponseEntity<PosTransaction> registerSale(@Valid @RequestBody RegisterSaleRequest request) {
        CompanyId companyId = CompanyContext.requireCompanyId();
        if (request.items() == null || request.items().isEmpty()) {
            throw new com.casrusil.siierpai.shared.domain.exception.UnprocessableEntityException(
                    "La venta no tiene productos");
        }

        List<PosTransactionItem> items = request.items().stream()
                .map(i -> new PosTransactionItem(UUID.randomUUID(), i.productId(), i.productName(), i.quantity(), i.unitPrice()))
                .collect(Collectors.toList());

        PosTransaction transaction = posUseCase.registerSale(companyId, request.posTerminalId(), request.cashierName(), request.paymentMethod(), items);
        return ResponseEntity.ok(transaction);
    }

    /**
     * Las ventas se completan al registrarse (stock, boleta y asiento en la
     * misma transacción). Responde cuántas ventas antiguas siguen pendientes,
     * sin procesarlas.
     */
    @PostMapping("/sync")
    public ResponseEntity<SyncResponse> syncPendingTransactions() {
        CompanyId companyId = CompanyContext.requireCompanyId();
        int pending = posUseCase.syncPendingTransactions(companyId);
        String message = pending == 0
                ? "No hay ventas pendientes: cada venta emite su boleta y su asiento al registrarse."
                : pending + " ventas anteriores a la integración siguen sin boleta ni asiento; "
                        + "revísalas con el contador, no se procesan automáticamente.";
        return ResponseEntity.ok(new SyncResponse(pending, message));
    }

    public record SyncResponse(int legacyPending, String message) {}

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
