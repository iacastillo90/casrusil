package com.casrusil.siierpai.modules.b2b.domain.port.out;

import com.casrusil.siierpai.modules.b2b.domain.model.CustomerOrder;

/**
 * Pasarela de pago en línea (Webpay, Mercado Pago, Flow, Khipu...). Cada proveedor se agrega
 * como un adaptador que implementa este puerto; sin adaptador configurado no se cobra en línea.
 */
public interface PaymentGatewayPort {

    boolean isConfigured();

    /** Cobra el total del pedido y devuelve la referencia del pago aprobado. */
    String charge(CustomerOrder order);
}
