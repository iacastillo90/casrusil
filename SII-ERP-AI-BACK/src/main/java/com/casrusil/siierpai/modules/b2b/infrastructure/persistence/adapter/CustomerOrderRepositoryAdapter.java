package com.casrusil.siierpai.modules.b2b.infrastructure.persistence.adapter;

import com.casrusil.siierpai.modules.b2b.domain.model.CustomerOrder;
import com.casrusil.siierpai.modules.b2b.domain.model.CustomerOrderItem;
import com.casrusil.siierpai.modules.b2b.domain.model.OrderStatus;
import com.casrusil.siierpai.modules.b2b.domain.port.out.CustomerOrderRepositoryPort;
import com.casrusil.siierpai.modules.b2b.infrastructure.persistence.entity.CustomerOrderEntity;
import com.casrusil.siierpai.modules.b2b.infrastructure.persistence.entity.CustomerOrderItemEntity;
import com.casrusil.siierpai.modules.b2b.infrastructure.persistence.repository.CustomerOrderJpaRepository;
import com.casrusil.siierpai.shared.domain.valueobject.UserId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class CustomerOrderRepositoryAdapter implements CustomerOrderRepositoryPort {

    private final CustomerOrderJpaRepository jpaRepository;

    @Override
    public CustomerOrder save(CustomerOrder order) {
        CustomerOrderEntity entity = jpaRepository.findById(order.getId()).orElse(null);

        if (entity == null) {
            entity = CustomerOrderEntity.builder()
                    .id(order.getId())
                    .companyId(order.getCompanyId())
                    .customerId(order.getCustomerId().value())
                    .status(order.getStatus().name())
                    .netAmount(order.getNetAmount())
                    .taxAmount(order.getTaxAmount())
                    .totalAmount(order.getTotalAmount())
                    .createdAt(order.getCreatedAt())
                    .build();
            for (CustomerOrderItem item : order.getItems()) {
                entity.addItem(toItemEntity(item));
            }
        }
        // Los montos y las líneas no cambian después de creado; solo el estado y el pago.
        entity.setStatus(order.getStatus().name());
        entity.setPaymentReference(order.getPaymentReference());
        entity.setPaidAt(order.getPaidAt());

        return mapToDomain(jpaRepository.save(entity));
    }

    @Override
    public Optional<CustomerOrder> findByIdAndCompanyId(UUID id, UUID companyId) {
        return jpaRepository.findByIdAndCompanyId(id, companyId).map(this::mapToDomain);
    }

    @Override
    public List<CustomerOrder> findByCompanyIdAndCustomerId(UUID companyId, UserId customerId) {
        return jpaRepository.findByCompanyIdAndCustomerIdOrderByCreatedAtDesc(companyId, customerId.value()).stream()
                .map(this::mapToDomain)
                .toList();
    }

    private CustomerOrderItemEntity toItemEntity(CustomerOrderItem item) {
        return CustomerOrderItemEntity.builder()
                .productId(item.productId())
                .sku(item.sku())
                .productName(item.productName())
                .quantity(item.quantity())
                .unitPrice(item.unitPrice())
                .build();
    }

    private CustomerOrder mapToDomain(CustomerOrderEntity entity) {
        List<CustomerOrderItem> items = entity.getItems().stream()
                .map(i -> new CustomerOrderItem(i.getProductId(), i.getSku(), i.getProductName(), i.getQuantity(),
                        i.getUnitPrice()))
                .toList();
        BigDecimal net = entity.getNetAmount() != null ? entity.getNetAmount() : entity.getTotalAmount();
        BigDecimal tax = entity.getTaxAmount() != null ? entity.getTaxAmount() : BigDecimal.ZERO;

        return CustomerOrder.restore(
                entity.getId(),
                entity.getCompanyId(),
                UserId.of(entity.getCustomerId()),
                items,
                net,
                tax,
                entity.getTotalAmount(),
                entity.getCreatedAt(),
                OrderStatus.valueOf(entity.getStatus()),
                entity.getPaymentReference(),
                entity.getPaidAt());
    }
}
