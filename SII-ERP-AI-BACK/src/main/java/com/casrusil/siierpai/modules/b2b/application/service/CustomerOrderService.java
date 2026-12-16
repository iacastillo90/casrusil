package com.casrusil.siierpai.modules.b2b.application.service;

import com.casrusil.siierpai.modules.b2b.domain.model.CustomerOrder;
import com.casrusil.siierpai.modules.b2b.domain.model.CustomerOrderItem;
import com.casrusil.siierpai.modules.b2b.domain.model.OrderStatus;
import com.casrusil.siierpai.modules.b2b.domain.port.in.CustomerOrderUseCase;
import com.casrusil.siierpai.modules.b2b.domain.port.out.CustomerOrderRepositoryPort;
import com.casrusil.siierpai.modules.b2b.domain.port.out.PaymentGatewayPort;
import com.casrusil.siierpai.modules.inventory.domain.model.Product;
import com.casrusil.siierpai.modules.inventory.domain.port.ProductRepositoryPort;
import com.casrusil.siierpai.shared.domain.exception.ResourceNotFoundException;
import com.casrusil.siierpai.shared.domain.valueobject.UserId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Pedidos B2B. Reglas:
 * <ul>
 * <li>El precio sale del catálogo de la empresa (precio neto de venta), nunca de quien pide.</li>
 * <li>Solo se piden productos activos con precio mayor a cero y con stock suficiente.</li>
 * <li>El pago en línea pasa por la pasarela configurada; sin pasarela, tesorería registra el
 * pago recibido con su referencia.</li>
 * </ul>
 */
@Service
public class CustomerOrderService implements CustomerOrderUseCase {

    static final int MAX_LINES = 100;
    private static final ZoneId CHILE = ZoneId.of("America/Santiago");

    private final CustomerOrderRepositoryPort orderRepository;
    private final ProductRepositoryPort productRepository;
    private final PaymentGatewayPort paymentGateway;

    public CustomerOrderService(CustomerOrderRepositoryPort orderRepository, ProductRepositoryPort productRepository,
            PaymentGatewayPort paymentGateway) {
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.paymentGateway = paymentGateway;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Product> catalog(UUID companyId) {
        return productRepository.findAllByCompanyId(companyId.toString()).stream()
                .filter(p -> p.getSalePrice() != null && p.getSalePrice().signum() > 0)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<CustomerOrder> listOrders(UUID companyId, UserId customerId) {
        return orderRepository.findByCompanyIdAndCustomerId(companyId, customerId);
    }

    @Override
    @Transactional
    public CustomerOrder createOrder(UUID companyId, UserId customerId, List<OrderLine> lines) {
        if (lines == null || lines.isEmpty()) {
            throw new IllegalArgumentException("El pedido debe tener al menos un producto");
        }
        if (lines.size() > MAX_LINES) {
            throw new IllegalArgumentException("El pedido admite hasta " + MAX_LINES + " productos");
        }
        // Agrupa líneas repetidas del mismo producto.
        Map<Long, Integer> quantities = new LinkedHashMap<>();
        for (OrderLine line : lines) {
            if (line.productId() == null) {
                throw new IllegalArgumentException("Cada línea debe indicar el producto");
            }
            if (line.quantity() <= 0) {
                throw new IllegalArgumentException("La cantidad debe ser mayor a cero");
            }
            quantities.merge(line.productId(), line.quantity(), Integer::sum);
        }

        List<CustomerOrderItem> items = new ArrayList<>();
        for (Map.Entry<Long, Integer> e : quantities.entrySet()) {
            Product product = productRepository.findByIdAndCompanyId(e.getKey(), companyId.toString())
                    .orElseThrow(() -> new IllegalArgumentException("El producto " + e.getKey() + " no está en el catálogo"));
            if (product.getSalePrice() == null || product.getSalePrice().signum() <= 0) {
                throw new IllegalArgumentException("El producto " + product.getName() + " no tiene precio de venta");
            }
            BigDecimal stock = product.getCurrentStock() == null ? BigDecimal.ZERO : product.getCurrentStock();
            if (stock.compareTo(BigDecimal.valueOf(e.getValue())) < 0) {
                throw new IllegalStateException("No hay stock suficiente de " + product.getName()
                        + " (disponible: " + stock.stripTrailingZeros().toPlainString() + ")");
            }
            items.add(new CustomerOrderItem(product.getId(), product.getSku(), product.getName(), e.getValue(),
                    product.getSalePrice()));
        }
        return orderRepository.save(CustomerOrder.create(companyId, customerId, items));
    }

    @Override
    @Transactional
    public CustomerOrder payOrder(UUID companyId, UUID orderId, UserId customerId) {
        CustomerOrder order = ownOrder(companyId, orderId, customerId);
        if (!paymentGateway.isConfigured()) {
            throw new IllegalStateException(
                    "El pago en línea no está habilitado. Paga por transferencia y tesorería registrará el pago.");
        }
        if (order.getStatus() != OrderStatus.PENDING) {
            throw new IllegalStateException("Solo se pagan pedidos pendientes");
        }
        String reference = paymentGateway.charge(order);
        order.markPaid(reference, LocalDateTime.now(CHILE));
        return orderRepository.save(order);
    }

    @Override
    @Transactional
    public CustomerOrder confirmPayment(UUID companyId, UUID orderId, String reference) {
        CustomerOrder order = orderRepository.findByIdAndCompanyId(orderId, companyId)
                .orElseThrow(() -> new ResourceNotFoundException("Pedido no encontrado"));
        order.markPaid(reference, LocalDateTime.now(CHILE));
        return orderRepository.save(order);
    }

    @Override
    @Transactional
    public CustomerOrder cancelOrder(UUID companyId, UUID orderId, UserId customerId) {
        CustomerOrder order = ownOrder(companyId, orderId, customerId);
        order.cancel();
        return orderRepository.save(order);
    }

    private CustomerOrder ownOrder(UUID companyId, UUID orderId, UserId customerId) {
        return orderRepository.findByIdAndCompanyId(orderId, companyId)
                .filter(o -> o.getCustomerId().equals(customerId))
                .orElseThrow(() -> new ResourceNotFoundException("Pedido no encontrado"));
    }
}
