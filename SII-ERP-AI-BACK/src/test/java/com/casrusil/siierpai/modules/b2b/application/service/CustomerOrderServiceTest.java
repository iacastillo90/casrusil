package com.casrusil.siierpai.modules.b2b.application.service;

import com.casrusil.siierpai.modules.b2b.domain.model.CustomerOrder;
import com.casrusil.siierpai.modules.b2b.domain.port.in.CustomerOrderUseCase.OrderLine;
import com.casrusil.siierpai.modules.b2b.domain.port.out.CustomerOrderRepositoryPort;
import com.casrusil.siierpai.modules.b2b.domain.port.out.PaymentGatewayPort;
import com.casrusil.siierpai.modules.inventory.domain.model.Product;
import com.casrusil.siierpai.modules.inventory.domain.port.ProductRepositoryPort;
import com.casrusil.siierpai.shared.domain.valueobject.UserId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CustomerOrderServiceTest {

    private static final UUID COMPANY = UUID.fromString("11111111-2222-3333-4444-555555555555");

    @Mock private CustomerOrderRepositoryPort orderRepository;
    @Mock private ProductRepositoryPort productRepository;
    @Mock private PaymentGatewayPort paymentGateway;

    private CustomerOrderService service;
    private final UserId customer = new UserId(UUID.randomUUID());

    @BeforeEach
    void setUp() {
        service = new CustomerOrderService(orderRepository, productRepository, paymentGateway);
    }

    private Product product(long id, String price, String stock) {
        return Product.builder().id(id).companyId(COMPANY.toString()).sku("SKU-" + id).name("Producto " + id)
                .salePrice(price == null ? null : new BigDecimal(price)).currentStock(new BigDecimal(stock)).build();
    }

    private static com.casrusil.siierpai.modules.b2b.domain.model.CustomerOrderItem item() {
        return new com.casrusil.siierpai.modules.b2b.domain.model.CustomerOrderItem(1L, "SKU-1", "Producto 1", 1,
                new BigDecimal("1000"));
    }

    @Test
    void usaElPrecioDelCatalogoAgrupaLineasYSumaIva() {
        when(productRepository.findByIdAndCompanyId(1L, COMPANY.toString()))
                .thenReturn(Optional.of(product(1, "1000", "10")));
        when(orderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        CustomerOrder order = service.createOrder(COMPANY, customer,
                List.of(new OrderLine(1L, 2), new OrderLine(1L, 3)));

        assertThat(order.getItems()).hasSize(1);
        assertThat(order.getItems().get(0).quantity()).isEqualTo(5);
        assertThat(order.getNetAmount()).isEqualByComparingTo("5000");
        assertThat(order.getTaxAmount()).isEqualByComparingTo("950");
        assertThat(order.getTotalAmount()).isEqualByComparingTo("5950");
    }

    @Test
    void rechazaProductosSinPrecioOSinStock() {
        when(productRepository.findByIdAndCompanyId(2L, COMPANY.toString()))
                .thenReturn(Optional.of(product(2, null, "10")));
        assertThatThrownBy(() -> service.createOrder(COMPANY, customer, List.of(new OrderLine(2L, 1))))
                .isInstanceOf(IllegalArgumentException.class);

        when(productRepository.findByIdAndCompanyId(3L, COMPANY.toString()))
                .thenReturn(Optional.of(product(3, "500", "1")));
        assertThatThrownBy(() -> service.createOrder(COMPANY, customer, List.of(new OrderLine(3L, 2))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("stock");
        verify(orderRepository, never()).save(any());
    }

    @Test
    void sinPasarelaNoCobra() {
        CustomerOrder order = CustomerOrder.create(COMPANY, customer, List.of(item()));
        when(orderRepository.findByIdAndCompanyId(order.getId(), COMPANY)).thenReturn(Optional.of(order));
        when(paymentGateway.isConfigured()).thenReturn(false);

        assertThatThrownBy(() -> service.payOrder(COMPANY, order.getId(), customer))
                .isInstanceOf(IllegalStateException.class);
        verify(paymentGateway, never()).charge(any());
    }

    @Test
    void unClienteNoVeNiPagaPedidosAjenos() {
        CustomerOrder order = CustomerOrder.create(COMPANY, new UserId(UUID.randomUUID()), List.of(item()));
        when(orderRepository.findByIdAndCompanyId(order.getId(), COMPANY)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> service.cancelOrder(COMPANY, order.getId(), customer))
                .hasMessageContaining("no encontrado");
    }
}
