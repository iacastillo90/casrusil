package com.casrusil.siierpai.modules.energy.infrastructure.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

/**
 * WebSocket configuration for real-time monitoring and messaging.
 */
@Configuration
@EnableWebSocketMessageBroker
public class WebSocketMessageBrokerConfig implements WebSocketMessageBrokerConfigurer {

    /** Mismos orígenes que CORS: un sitio ajeno no puede abrir el WebSocket con la cookie del usuario. */
    @org.springframework.beans.factory.annotation.Value("${app.cors.allowed-origins:http://localhost:3000}")
    private String allowedOriginsRaw;

    String[] allowedOrigins() {
        return java.util.Arrays.stream(allowedOriginsRaw.split(","))
                .map(String::trim).filter(o -> !o.isEmpty() && !o.equals("*")).toArray(String[]::new);
    }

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
                .setAllowedOriginPatterns(allowedOrigins())
                .withSockJS();

        registry.addEndpoint("/ws/alerts")
                .setAllowedOriginPatterns(allowedOrigins())
                .withSockJS();

        registry.addEndpoint("/ws/metrics")
                .setAllowedOriginPatterns(allowedOrigins())
                .withSockJS();
    }
}
