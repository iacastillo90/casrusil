package com.casrusil.siierpai.modules.invoicing.infrastructure.persistence.entity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "invoice_drafts", schema = "invoicing")
public class InvoiceDraftEntity {

    @Id
    private UUID id;

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "quote_id", nullable = false)
    private UUID quoteId;

    @Column(name = "tipo_dte", nullable = false)
    private int tipoDte;

    @Column(name = "receiver_rut", nullable = false, length = 20)
    private String receiverRut;

    @Column(name = "receiver_name")
    private String receiverName;

    @Column(name = "net_amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal netAmount;

    @Column(name = "exempt_amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal exemptAmount;

    @Column(name = "tax_amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal taxAmount;

    @Column(name = "total_amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal totalAmount;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "invoice_id")
    private UUID invoiceId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "emitted_at")
    private Instant emittedAt;

    @OneToMany(mappedBy = "draft", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("lineNumber ASC")
    private List<InvoiceDraftLineEntity> lines = new ArrayList<>();

    protected InvoiceDraftEntity() {
    }

    public InvoiceDraftEntity(UUID id, UUID companyId, UUID quoteId, int tipoDte, String receiverRut,
            String receiverName, BigDecimal netAmount, BigDecimal exemptAmount, BigDecimal taxAmount,
            BigDecimal totalAmount, String status, UUID invoiceId, Instant createdAt, Instant emittedAt) {
        this.id = id;
        this.companyId = companyId;
        this.quoteId = quoteId;
        this.tipoDte = tipoDte;
        this.receiverRut = receiverRut;
        this.receiverName = receiverName;
        this.netAmount = netAmount;
        this.exemptAmount = exemptAmount;
        this.taxAmount = taxAmount;
        this.totalAmount = totalAmount;
        this.status = status;
        this.invoiceId = invoiceId;
        this.createdAt = createdAt;
        this.emittedAt = emittedAt;
    }

    /** Solo cambia el estado (las líneas y montos del borrador no se editan en el servidor). */
    public void updateState(String status, UUID invoiceId, Instant emittedAt) {
        this.status = status;
        this.invoiceId = invoiceId;
        this.emittedAt = emittedAt;
    }

    public UUID getId() { return id; }
    public UUID getCompanyId() { return companyId; }
    public UUID getQuoteId() { return quoteId; }
    public int getTipoDte() { return tipoDte; }
    public String getReceiverRut() { return receiverRut; }
    public String getReceiverName() { return receiverName; }
    public BigDecimal getNetAmount() { return netAmount; }
    public BigDecimal getExemptAmount() { return exemptAmount; }
    public BigDecimal getTaxAmount() { return taxAmount; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public String getStatus() { return status; }
    public UUID getInvoiceId() { return invoiceId; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getEmittedAt() { return emittedAt; }
    public List<InvoiceDraftLineEntity> getLines() { return lines; }
}
