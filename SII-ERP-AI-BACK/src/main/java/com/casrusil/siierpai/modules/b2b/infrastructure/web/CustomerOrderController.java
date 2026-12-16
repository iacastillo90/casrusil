package com.casrusil.siierpai.modules.b2b.infrastructure.web;

import com.casrusil.siierpai.modules.b2b.domain.model.CustomerOrder;
import com.casrusil.siierpai.modules.b2b.domain.port.in.CustomerOrderUseCase;
import com.casrusil.siierpai.modules.b2b.domain.port.in.CustomerOrderUseCase.OrderLine;
import com.casrusil.siierpai.shared.domain.valueobject.UserId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Pedidos B2B dentro de la empresa de la sesión. Cualquier usuario autenticado de la empresa
 * pide para sí mismo con precios del catálogo; tesorería registra los pagos recibidos.
 */
@RestController
@RequestMapping("/api/v1/b2b")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class CustomerOrderController {

    private final CustomerOrderUseCase customerOrderUseCase;

    @GetMapping("/catalog")
    public List<CatalogItem> catalog() {
        return customerOrderUseCase.catalog(companyId()).stream()
                .map(p -> new CatalogItem(p.getId(), p.getSku(), p.getName(), p.getSalePrice(), p.getCurrentStock()))
                .toList();
    }

    @GetMapping("/orders/my-orders")
    public List<OrderResponse> myOrders() {
        return customerOrderUseCase.listOrders(companyId(), currentUserId()).stream()
                .map(OrderResponse::from)
                .toList();
    }

    @PostMapping("/orders")
    public ResponseEntity<OrderResponse> createOrder(@Valid @RequestBody CreateOrderRequest request) {
        List<OrderLine> lines = request.items().stream()
                .map(i -> new OrderLine(i.productId(), i.quantity()))
                .toList();
        CustomerOrder order = customerOrderUseCase.createOrder(companyId(), currentUserId(), lines);
        return ResponseEntity.status(HttpStatus.CREATED).body(OrderResponse.from(order));
    }

    @PostMapping("/orders/{id}/pay")
    public OrderResponse payOrder(@PathVariable UUID id) {
        return OrderResponse.from(customerOrderUseCase.payOrder(companyId(), id, currentUserId()));
    }

    @PostMapping("/orders/{id}/cancel")
    public OrderResponse cancelOrder(@PathVariable UUID id) {
        return OrderResponse.from(customerOrderUseCase.cancelOrder(companyId(), id, currentUserId()));
    }

    @PostMapping("/orders/{id}/confirm-payment")
    @PreAuthorize("hasAnyRole('ADMIN','TREASURER','ACCOUNTANT')")
    public OrderResponse confirmPayment(@PathVariable UUID id, @Valid @RequestBody ConfirmPaymentRequest request) {
        return OrderResponse.from(customerOrderUseCase.confirmPayment(companyId(), id, request.reference()));
    }

    private static UUID companyId() {
        return CompanyContext.requireCompanyId().value();
    }

    private static UserId currentUserId() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof UserId userId)) {
            throw new org.springframework.security.access.AccessDeniedException("Sesión inválida");
        }
        return userId;
    }

    public record CatalogItem(Long productId, String sku, String name, BigDecimal netPrice, BigDecimal stock) {
    }

    public record CreateOrderRequest(@NotNull @NotEmpty @Size(max = 100) List<@Valid ItemRequest> items) {
    }

    public record ItemRequest(@NotNull Long productId, @Positive @Max(100000) int quantity) {
    }

    public record ConfirmPaymentRequest(@NotBlank @Size(max = 120) String reference) {
    }

    public record OrderItemResponse(Long productId, String sku, String productName, int quantity,
            BigDecimal unitPrice, BigDecimal subtotal) {
    }

    public record OrderResponse(
            UUID id,
            String status,
            BigDecimal netAmount,
            BigDecimal taxAmount,
            BigDecimal totalAmount,
            List<OrderItemResponse> items,
            String paymentReference,
            String createdAt) {

        static OrderResponse from(CustomerOrder order) {
            List<OrderItemResponse> items = order.getItems().stream()
                    .map(i -> new OrderItemResponse(i.productId(), i.sku(), i.productName(), i.quantity(),
                            i.unitPrice(), i.subtotal()))
                    .toList();
            return new OrderResponse(order.getId(), order.getStatus().name(), order.getNetAmount(),
                    order.getTaxAmount(), order.getTotalAmount(), items, order.getPaymentReference(),
                    order.getCreatedAt().toString());
        }
    }
}
