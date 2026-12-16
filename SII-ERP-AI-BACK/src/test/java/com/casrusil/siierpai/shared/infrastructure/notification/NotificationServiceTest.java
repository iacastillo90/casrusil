package com.casrusil.siierpai.shared.infrastructure.notification;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NotificationServiceTest {

    @Test
    void limitaLasConexionesAbiertasPorUsuario() {
        NotificationService service = new NotificationService();
        for (int i = 0; i < NotificationService.MAX_EMITTERS_PER_USER + 3; i++) {
            service.subscribe("usuario-1");
        }
        assertEquals(NotificationService.MAX_EMITTERS_PER_USER, service.openConnections("usuario-1"));
        assertEquals(0, service.openConnections("usuario-2"));
    }
}
