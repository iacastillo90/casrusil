package com.casrusil.siierpai.modules.invoicing.infrastructure.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "processing_errors", schema = "invoicing")
public class InvoiceProcessingErrorEntity {

    @Id
    private UUID id;

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "source", nullable = false, length = 40)
    private String source;

    @Column(name = "reference", nullable = false, length = 200)
    private String reference;

    @Column(name = "error_code", nullable = false, length = 60)
    private String errorCode;

    @Column(name = "message", nullable = false, length = 1000)
    private String message;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    public InvoiceProcessingErrorEntity() {
    }

    public InvoiceProcessingErrorEntity(UUID id, UUID companyId, String source, String reference, String errorCode,
            String message, Instant occurredAt, Instant resolvedAt) {
        this.id = id;
        this.companyId = companyId;
        this.source = source;
        this.reference = reference;
        this.errorCode = errorCode;
        this.message = message;
        this.occurredAt = occurredAt;
        this.resolvedAt = resolvedAt;
    }

    public UUID getId() { return id; }
    public UUID getCompanyId() { return companyId; }
    public String getSource() { return source; }
    public String getReference() { return reference; }
    public String getErrorCode() { return errorCode; }
    public String getMessage() { return message; }
    public Instant getOccurredAt() { return occurredAt; }
    public Instant getResolvedAt() { return resolvedAt; }
}
