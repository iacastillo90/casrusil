package com.casrusil.siierpai.modules.energy.infrastructure.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

/**
 * WebSocket configuration for real-time monitoring and messaging.
 */
// P6 / ronda 2: el broker STOMP difunde en /topic/* (métricas del dashboard, alertas, sesiones,
// estado de estaciones) a cualquier suscriptor, sin separar empresas. El front no lo usa: con el
// flag de la P0 apagado no se registran /ws/dashboard, /ws/alerts ni /ws/metrics (404).
// El WebSocket OCPP de los cargadores (WebSocketConfig) no cambia.
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(prefix = "app.features.energy-admin", name = "enabled", havingValue = "true", matchIfMissing = false)
@Configuration
@EnableWebSocketMessageBroker
public class WebSocketMessageBrokerConfig implements WebSocketMessageBrokerConfigurer {

    @Override
    public void configureMessageBroker(MessageBrokerRegistry config) {
        // Enable a simple in-memory message broker
        config.enableSimpleBroker("/topic", "/queue");

        // Prefix for messages from clients
        config.setApplicationDestinationPrefixes("/app");
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        // Register STOMP endpoints
        registry.addEndpoint("/ws/dashboard")
                .setAllowedOriginPatterns("*")
                .withSockJS();

        registry.addEndpoint("/ws/alerts")
                .setAllowedOriginPatterns("*")
                .withSockJS();

        registry.addEndpoint("/ws/metrics")
                .setAllowedOriginPatterns("*")
                .withSockJS();
    }
}
