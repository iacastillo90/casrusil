package com.casrusil.siierpai.modules.accounting.application.support;

import com.casrusil.siierpai.shared.domain.valueobject.UserId;
import com.casrusil.siierpai.shared.infrastructure.context.UserContext;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Usuario autenticado que ejecuta una acción contable (p. ej. un cierre). Sale de
 * la sesión: {@code UserContext} si está enlazado, o el principal que deja el
 * filtro JWT. Nunca de la petición.
 */
public final class CurrentActor {

    private CurrentActor() {
    }

    public static UserId require() {
        UserId fromContext = UserContext.getUserId();
        if (fromContext != null) {
            return fromContext;
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof UserId userId) {
            return userId;
        }
        throw new IllegalStateException("No hay usuario autenticado para registrar la acción");
    }
}
