package com.casrusil.siierpai.modules.invoicing.infrastructure.persistence.entity;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "invoice_drafts")
public class InvoiceDraftEntity {

    @Id
    private UUID id;

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "source_type", nullable = false, length = 30)
    private String sourceType;

    @Column(name = "source_id")
    private UUID sourceId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "receiver_rut", length = 20)
    private String receiverRut;

    @Column(name = "receiver_name")
    private String receiverName;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "issued_invoice_id")
    private UUID issuedInvoiceId;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "invoice_draft_lines", joinColumns = @JoinColumn(name = "draft_id"))
    @OrderColumn(name = "line_number")
    private List<LineEmbeddable> lines = new ArrayList<>();

    @Embeddable
    public static class LineEmbeddable {
        @Column(name = "description", nullable = false, length = 500)
        private String description;

        @Column(name = "quantity", nullable = false, precision = 19, scale = 4)
        private BigDecimal quantity;

        @Column(name = "unit_price", nullable = false, precision = 19, scale = 4)
        private BigDecimal unitPrice;

        public LineEmbeddable() {
        }

        public LineEmbeddable(String description, BigDecimal quantity, BigDecimal unitPrice) {
            this.description = description;
            this.quantity = quantity;
            this.unitPrice = unitPrice;
        }

        public String getDescription() { return description; }
        public BigDecimal getQuantity() { return quantity; }
        public BigDecimal getUnitPrice() { return unitPrice; }
    }

    public InvoiceDraftEntity() {
    }

    public InvoiceDraftEntity(UUID id, UUID companyId, String sourceType, UUID sourceId, Instant createdAt,
            String receiverRut, String receiverName, String status, List<LineEmbeddable> lines) {
        this.id = id;
        this.companyId = companyId;
        this.sourceType = sourceType;
        this.sourceId = sourceId;
        this.createdAt = createdAt;
        this.receiverRut = receiverRut;
        this.receiverName = receiverName;
        this.status = status;
        this.lines = new ArrayList<>(lines);
    }

    public InvoiceDraftEntity(UUID id, UUID companyId, String sourceType, UUID sourceId, Instant createdAt,
            String receiverRut, String receiverName, String status, List<LineEmbeddable> lines,
            UUID issuedInvoiceId) {
        this(id, companyId, sourceType, sourceId, createdAt, receiverRut, receiverName, status, lines);
        this.issuedInvoiceId = issuedInvoiceId;
    }

    public UUID getId() { return id; }
    public UUID getCompanyId() { return companyId; }
    public String getSourceType() { return sourceType; }
    public UUID getSourceId() { return sourceId; }
    public Instant getCreatedAt() { return createdAt; }
    public String getReceiverRut() { return receiverRut; }
    public String getReceiverName() { return receiverName; }
    public String getStatus() { return status; }
    public List<LineEmbeddable> getLines() { return lines; }
    public UUID getIssuedInvoiceId() { return issuedInvoiceId; }
}
