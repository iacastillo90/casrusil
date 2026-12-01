package com.casrusil.siierpai.modules.energy.infrastructure.adapter.in.websocket;

import com.casrusil.siierpai.modules.energy.application.service.monitoring.DashboardService;
import com.casrusil.siierpai.modules.energy.application.service.monitoring.WebSocketEventPublisher;
import com.casrusil.siierpai.modules.energy.domain.model.monitoring.DashboardMetrics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.simp.annotation.SendToUser;
import org.springframework.stereotype.Controller;

/**
 * WebSocket controller for real-time dashboard updates.
 */
// P6 / ronda 2: cada 5 s publicaba a cualquier usuario autenticado métricas de carga, energía y
// revenue sumadas de todas las empresas. El front no lo usa: apagado con el flag de la P0.
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(prefix = "app.features.energy-admin", name = "enabled", havingValue = "true", matchIfMissing = false)
@Controller
public class DashboardWebSocketController {

    private static final Logger logger = LoggerFactory.getLogger(DashboardWebSocketController.class);

    private final DashboardService dashboardService;
    private final WebSocketEventPublisher eventPublisher;

    public DashboardWebSocketController(
            DashboardService dashboardService,
            WebSocketEventPublisher eventPublisher) {
        this.dashboardService = dashboardService;
        this.eventPublisher = eventPublisher;
    }

    /**
     * Responde las métricas solo a quien las pidió (C7 / P6): con {@code @SendTo} al tópico
     * global, las métricas de una empresa llegaban a todos los suscriptores. Sigue apagado
     * por el flag: el canal STOMP todavía no fija la empresa del usuario.
     */
    @MessageMapping("/dashboard/metrics/request")
    @SendToUser("/queue/dashboard/metrics")
    public DashboardMetrics requestMetrics() {
        logger.debug("Received WebSocket request for dashboard metrics");
        return dashboardService.getCurrentMetrics();
    }

    // C7 / P6: se quitaron las difusiones programadas cada 5 s y 30 s. Publicaban en un
    // tópico global, sin usuario ni empresa, métricas que ahora son por empresa: no hay una
    // empresa a la cual atribuirlas. Si el panel en vivo vuelve, debe publicar por empresa.
}
