package com.casrusil.siierpai.modules.b2b.domain.port.in;

import com.casrusil.siierpai.modules.b2b.domain.model.CustomerOrder;
import com.casrusil.siierpai.modules.inventory.domain.model.Product;
import com.casrusil.siierpai.shared.domain.valueobject.UserId;

import java.util.List;
import java.util.UUID;

public interface CustomerOrderUseCase {

    record OrderLine(Long productId, int quantity) {
    }

    List<Product> catalog(UUID companyId);

    List<CustomerOrder> listOrders(UUID companyId, UserId customerId);

    CustomerOrder createOrder(UUID companyId, UserId customerId, List<OrderLine> lines);

    /** Pago en línea por quien hizo el pedido; requiere pasarela configurada. */
    CustomerOrder payOrder(UUID companyId, UUID orderId, UserId customerId);

    /** Registro manual de un pago recibido (por ejemplo, una transferencia) por tesorería. */
    CustomerOrder confirmPayment(UUID companyId, UUID orderId, String reference);

    CustomerOrder cancelOrder(UUID companyId, UUID orderId, UserId customerId);
}
