package com.casrusil.siierpai.modules.b2b.domain.model;

import com.casrusil.siierpai.shared.domain.valueobject.UserId;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Pedido B2B de un usuario dentro de su empresa.
 *
 * <p>Montos en pesos chilenos, redondeados al peso: neto = suma de líneas, IVA = 19% del neto
 * (DL 825, art. 14) y total = neto + IVA.</p>
 */
public class CustomerOrder {

    public static final BigDecimal IVA_RATE = new BigDecimal("0.19");

    private final UUID id;
    private final UUID companyId;
    private final UserId customerId;
    private final List<CustomerOrderItem> items;
    private final BigDecimal netAmount;
    private final BigDecimal taxAmount;
    private final BigDecimal totalAmount;
    private final LocalDateTime createdAt;
    private OrderStatus status;
    private String paymentReference;
    private LocalDateTime paidAt;

    private CustomerOrder(UUID id, UUID companyId, UserId customerId, List<CustomerOrderItem> items,
            BigDecimal netAmount, BigDecimal taxAmount, BigDecimal totalAmount, LocalDateTime createdAt,
            OrderStatus status, String paymentReference, LocalDateTime paidAt) {
        this.id = id;
        this.companyId = companyId;
        this.customerId = customerId;
        this.items = items;
        this.netAmount = netAmount;
        this.taxAmount = taxAmount;
        this.totalAmount = totalAmount;
        this.createdAt = createdAt;
        this.status = status;
        this.paymentReference = paymentReference;
        this.paidAt = paidAt;
    }

    public static CustomerOrder create(UUID companyId, UserId customerId, List<CustomerOrderItem> items) {
        if (companyId == null) {
            throw new IllegalArgumentException("companyId is required");
        }
        if (customerId == null) {
            throw new IllegalArgumentException("customerId is required");
        }
        if (items == null || items.isEmpty()) {
            throw new IllegalArgumentException("order must have at least one item");
        }

        List<CustomerOrderItem> itemCopy = List.copyOf(items);
        BigDecimal net = itemCopy.stream()
                .map(CustomerOrderItem::subtotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(0, RoundingMode.HALF_UP);
        BigDecimal tax = net.multiply(IVA_RATE).setScale(0, RoundingMode.HALF_UP);

        return new CustomerOrder(UUID.randomUUID(), companyId, customerId, itemCopy, net, tax, net.add(tax),
                LocalDateTime.now(), OrderStatus.PENDING, null, null);
    }

    public static CustomerOrder restore(UUID id, UUID companyId, UserId customerId, List<CustomerOrderItem> items,
            BigDecimal netAmount, BigDecimal taxAmount, BigDecimal totalAmount, LocalDateTime createdAt,
            OrderStatus status, String paymentReference, LocalDateTime paidAt) {
        return new CustomerOrder(id, companyId, customerId, List.copyOf(items), netAmount, taxAmount, totalAmount,
                createdAt, status, paymentReference, paidAt);
    }

    /** Marca el pedido como pagado con la referencia del pago (transferencia, pasarela, etc.). */
    public void markPaid(String reference, LocalDateTime when) {
        if (status == OrderStatus.PAID) {
            throw new IllegalStateException("El pedido ya está pagado");
        }
        if (status == OrderStatus.CANCELLED) {
            throw new IllegalStateException("El pedido está anulado y no se puede pagar");
        }
        if (reference == null || reference.isBlank()) {
            throw new IllegalArgumentException("Indica la referencia del pago");
        }
        this.status = OrderStatus.PAID;
        this.paymentReference = reference.trim();
        this.paidAt = when;
    }

    public void cancel() {
        if (status == OrderStatus.PAID) {
            throw new IllegalStateException("Un pedido pagado no se anula; corresponde una nota de crédito");
        }
        this.status = OrderStatus.CANCELLED;
    }

    public UUID getId() { return id; }
    public UUID getCompanyId() { return companyId; }
    public UserId getCustomerId() { return customerId; }
    public List<CustomerOrderItem> getItems() { return items; }
    public BigDecimal getNetAmount() { return netAmount; }
    public BigDecimal getTaxAmount() { return taxAmount; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public OrderStatus getStatus() { return status; }
    public String getPaymentReference() { return paymentReference; }
    public LocalDateTime getPaidAt() { return paidAt; }
}
