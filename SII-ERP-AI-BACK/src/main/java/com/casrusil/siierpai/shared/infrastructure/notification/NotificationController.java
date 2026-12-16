package com.casrusil.siierpai.shared.infrastructure.notification;

import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

    private final NotificationService notificationService;

    private final com.casrusil.siierpai.modules.sso.domain.port.out.UserRepository userRepository;

    public NotificationController(NotificationService notificationService,
            com.casrusil.siierpai.modules.sso.domain.port.out.UserRepository userRepository) {
        this.notificationService = notificationService;
        this.userRepository = userRepository;
    }

    @GetMapping("/subscribe")
    public SseEmitter subscribe() {
        // El usuario sale del JWT. Antes venía en ?userId= y cualquiera podía
        // escuchar las notificaciones de otra persona.
        var userId = com.casrusil.siierpai.shared.infrastructure.context.UserContext.requireAuthenticatedUserId();
        return notificationService.subscribe(userId.value().toString());
    }

    @GetMapping("/preferences")
    public ResponseEntity<java.util.Map<String, String>> getPreferences() {
        // Get current user from context
        // Check if CompanyContext/UserContext is available or use SecurityContext
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if (auth == null
                || !(auth.getPrincipal() instanceof com.casrusil.siierpai.shared.domain.valueobject.UserId userId)) {
            return ResponseEntity.status(401).build();
        }

        return userRepository.findById(userId)
                .map(u -> ResponseEntity.ok(u.getPreferences()))
                .orElse(ResponseEntity.notFound().build());
    }

    /** Preferencias que el usuario puede cambiar desde Configuración; el resto se ignora. */
    private static final java.util.Set<String> EDITABLE_PREFERENCES = java.util.Set.of("email", "push", "marketing");

    @PutMapping("/preferences")
    public ResponseEntity<java.util.Map<String, String>> updatePreferences(
            @RequestBody java.util.Map<String, String> preferences) {
        var userId = com.casrusil.siierpai.shared.infrastructure.context.UserContext.requireAuthenticatedUserId();
        var user = userRepository.findById(userId)
                .orElseThrow(() -> new com.casrusil.siierpai.shared.domain.exception.ResourceNotFoundException(
                        "Usuario no encontrado"));
        preferences.forEach((key, value) -> {
            if (!EDITABLE_PREFERENCES.contains(key)) {
                return;
            }
            if (!"true".equals(value) && !"false".equals(value)) {
                throw new IllegalArgumentException("La preferencia " + key + " debe ser true o false");
            }
            user.setPreference(key, value);
        });
        return ResponseEntity.ok(userRepository.save(user).getPreferences());
    }
}
