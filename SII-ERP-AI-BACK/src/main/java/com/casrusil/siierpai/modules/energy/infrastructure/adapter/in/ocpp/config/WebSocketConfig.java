package com.casrusil.siierpai.modules.energy.infrastructure.adapter.in.ocpp.config;

import com.casrusil.siierpai.modules.energy.infrastructure.adapter.in.ocpp.handler.OcppWebSocketHandler;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/**
 * Configuración de WebSocket para OCPP.
 * 
 * Endpoint: ws://localhost:8080/ocpp/{ocppId}
 *
 * Apagado por defecto ({@code ocpp.enabled=false}): Casrusil no opera cargadores hoy. Se enciende
 * con OCPP_ENABLED=true cuando exista un operador real, junto con OCPP_OPERATOR_COMPANY_ID.
 */
@Configuration
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "ocpp.enabled", havingValue = "true")
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final OcppWebSocketHandler ocppHandler;

    /**
     * Los cargadores no envían cabecera Origin, así que esta lista solo frena a navegadores
     * de otros sitios; la autenticación del cargador la hace el handler OCPP.
     */
    @org.springframework.beans.factory.annotation.Value("${app.cors.allowed-origins:http://localhost:3000}")
    private String allowedOriginsRaw;

    public WebSocketConfig(OcppWebSocketHandler ocppHandler) {
        this.ocppHandler = ocppHandler;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(ocppHandler, "/ocpp/{ocppId}")
                .setAllowedOrigins(java.util.Arrays.stream(allowedOriginsRaw.split(","))
                        .map(String::trim).filter(o -> !o.isEmpty() && !o.equals("*")).toArray(String[]::new));
    }
}
