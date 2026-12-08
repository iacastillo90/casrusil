package com.casrusil.siierpai.modules.ai_assistant.domain.model;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.List;

/**
 * Mensaje de una conversación con el asistente.
 *
 * @param role          user, assistant, system
 * @param content       texto
 * @param timestamp     instante
 * @param verification  resultado de la validación de montos (solo assistant)
 * @param sources       herramientas cuyos datos respaldan la respuesta
 * @param pendingAction acción de escritura que espera aprobación humana, si la hay
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Message(
        String role,
        String content,
        Instant timestamp,
        Verification verification,
        List<String> sources,
        PendingAction pendingAction) {

    /** Validación de montos de una respuesta del asistente. */
    public enum Verification {
        /** Todos los montos de la respuesta aparecen en los datos de las herramientas. */
        VERIFICADO,
        /** La respuesta no contiene montos. */
        SIN_MONTOS,
        /** Había montos sin respaldo: la respuesta del modelo se reemplazó. */
        BLOQUEADO,
        /** Respuesta de sistema (error, aprobación, rechazo): no proviene del modelo. */
        SISTEMA
    }

    public Message {
        if (timestamp == null)
            timestamp = Instant.now();
        sources = sources == null ? null : List.copyOf(sources);
    }

    public Message(String role, String content, Instant timestamp) {
        this(role, content, timestamp, null, null, null);
    }

    public static Message user(String content) {
        return new Message("user", content, Instant.now());
    }

    public static Message assistant(String content) {
        return new Message("assistant", content, Instant.now());
    }

    public static Message assistant(String content, Verification verification, List<String> sources,
            PendingAction pendingAction) {
        return new Message("assistant", content, Instant.now(), verification, sources, pendingAction);
    }

    public static Message system(String content) {
        return new Message("system", content, Instant.now());
    }
}
