package com.casrusil.siierpai.modules.ai_assistant.domain.model;

import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.domain.valueobject.UserId;
import com.fasterxml.jackson.annotation.JsonIgnore;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Acción de escritura propuesta por el asistente que espera aprobación humana.
 * No se ejecuta nada hasta que el mismo usuario, en la misma empresa, la aprueba.
 */
public class PendingAction {

    public enum Status {
        PENDIENTE, EJECUTADA, RECHAZADA, EXPIRADA, FALLIDA
    }

    public static final Duration TTL = Duration.ofMinutes(15);

    private final UUID id;
    private final UUID conversationId;
    private final CompanyId companyId;
    private final UserId userId;
    private final String toolName;
    private final ToolArguments arguments;
    private final String summary;
    private final Instant createdAt;
    private Status status;

    public PendingAction(UUID conversationId, CompanyId companyId, UserId userId, String toolName,
            ToolArguments arguments, String summary) {
        this.id = UUID.randomUUID();
        this.conversationId = conversationId;
        this.companyId = companyId;
        this.userId = userId;
        this.toolName = toolName;
        this.arguments = arguments;
        this.summary = summary;
        this.createdAt = Instant.now();
        this.status = Status.PENDIENTE;
    }

    public UUID getId() {
        return id;
    }

    public UUID getConversationId() {
        return conversationId;
    }

    @JsonIgnore
    public CompanyId getCompanyId() {
        return companyId;
    }

    @JsonIgnore
    public UserId getUserId() {
        return userId;
    }

    public String getToolName() {
        return toolName;
    }

    public Map<String, Object> getArguments() {
        return arguments.asMap();
    }

    @JsonIgnore
    public ToolArguments toolArguments() {
        return arguments;
    }

    public String getSummary() {
        return summary;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getExpiresAt() {
        return createdAt.plus(TTL);
    }

    public synchronized Status getStatus() {
        if (status == Status.PENDIENTE && Instant.now().isAfter(getExpiresAt())) {
            status = Status.EXPIRADA;
        }
        return status;
    }

    /** Pasa de PENDIENTE al estado final; false si ya no estaba pendiente (uso único). */
    public synchronized boolean transition(Status target) {
        if (getStatus() != Status.PENDIENTE) {
            return false;
        }
        status = target;
        return true;
    }

    public synchronized void markFailed() {
        status = Status.FALLIDA;
    }
}
