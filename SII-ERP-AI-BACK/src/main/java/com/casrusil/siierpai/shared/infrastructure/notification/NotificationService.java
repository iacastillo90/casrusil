package com.casrusil.siierpai.shared.infrastructure.notification;

import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

@Service
public class NotificationService {

    /** Conexiones abiertas máximas por usuario (pestañas); la más antigua se cierra. */
    static final int MAX_EMITTERS_PER_USER = 5;
    /** Tiempo máximo de una conexión; el navegador reconecta solo. */
    static final long EMITTER_TIMEOUT_MS = 30 * 60 * 1000L;

    // Concurrente: se suscribe y se notifica desde hilos distintos.
    private final Map<String, CopyOnWriteArrayList<SseEmitter>> emitters = new java.util.concurrent.ConcurrentHashMap<>();

    public SseEmitter subscribe(String userId) {
        SseEmitter emitter = new SseEmitter(EMITTER_TIMEOUT_MS);
        CopyOnWriteArrayList<SseEmitter> userEmitters = emitters.computeIfAbsent(userId, k -> new CopyOnWriteArrayList<>());
        userEmitters.add(emitter);
        while (userEmitters.size() > MAX_EMITTERS_PER_USER) {
            SseEmitter oldest = userEmitters.remove(0);
            oldest.complete();
        }

        emitter.onCompletion(() -> removeEmitter(userId, emitter));
        emitter.onTimeout(() -> removeEmitter(userId, emitter));
        emitter.onError((e) -> removeEmitter(userId, emitter));

        return emitter;
    }

    public void sendNotification(String userId, String message) {
        CopyOnWriteArrayList<SseEmitter> userEmitters = emitters.get(userId);
        if (userEmitters != null) {
            for (SseEmitter emitter : userEmitters) {
                try {
                    emitter.send(SseEmitter.event().name("notification").data(message));
                } catch (IOException e) {
                    removeEmitter(userId, emitter);
                }
            }
        }
    }

    private void removeEmitter(String userId, SseEmitter emitter) {
        CopyOnWriteArrayList<SseEmitter> userEmitters = emitters.get(userId);
        if (userEmitters != null) {
            userEmitters.remove(emitter);
            if (userEmitters.isEmpty()) {
                emitters.remove(userId, userEmitters);
            }
        }
    }

    int openConnections(String userId) {
        CopyOnWriteArrayList<SseEmitter> userEmitters = emitters.get(userId);
        return userEmitters == null ? 0 : userEmitters.size();
    }
}
