package com.casrusil.siierpai.modules.b2b.infrastructure.payment;

import com.casrusil.siierpai.modules.b2b.domain.model.CustomerOrder;
import com.casrusil.siierpai.modules.b2b.domain.port.out.PaymentGatewayPort;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Pasarela por defecto mientras no haya un proveedor configurado: nunca cobra, así que el pago
 * en línea responde que no está disponible y el pago se registra desde administración.
 */
@Configuration
public class UnconfiguredPaymentGateway {

    @Bean
    @ConditionalOnMissingBean(PaymentGatewayPort.class)
    public PaymentGatewayPort paymentGatewayPort() {
        return new PaymentGatewayPort() {
            @Override
            public boolean isConfigured() {
                return false;
            }

            @Override
            public String charge(CustomerOrder order) {
                throw new IllegalStateException("No hay pasarela de pago configurada");
            }
        };
    }
}
