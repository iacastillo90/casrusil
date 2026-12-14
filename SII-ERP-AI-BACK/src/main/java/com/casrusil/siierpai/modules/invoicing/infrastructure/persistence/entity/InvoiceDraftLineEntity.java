package com.casrusil.siierpai.modules.invoicing.infrastructure.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "invoice_draft_lines", schema = "invoicing")
public class InvoiceDraftLineEntity {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "draft_id", nullable = false)
    private InvoiceDraftEntity draft;

    @Column(name = "line_number", nullable = false)
    private int lineNumber;

    @Column(name = "description", nullable = false)
    private String description;

    @Column(name = "quantity", nullable = false, precision = 19, scale = 4)
    private BigDecimal quantity;

    @Column(name = "unit_price", nullable = false, precision = 19, scale = 4)
    private BigDecimal unitPrice;

    @Column(name = "amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "exempt", nullable = false)
    private boolean exempt;

    protected InvoiceDraftLineEntity() {
    }

    public InvoiceDraftLineEntity(UUID id, InvoiceDraftEntity draft, int lineNumber, String description,
            BigDecimal quantity, BigDecimal unitPrice, BigDecimal amount, boolean exempt) {
        this.id = id;
        this.draft = draft;
        this.lineNumber = lineNumber;
        this.description = description;
        this.quantity = quantity;
        this.unitPrice = unitPrice;
        this.amount = amount;
        this.exempt = exempt;
    }

    public UUID getId() { return id; }
    public int getLineNumber() { return lineNumber; }
    public String getDescription() { return description; }
    public BigDecimal getQuantity() { return quantity; }
    public BigDecimal getUnitPrice() { return unitPrice; }
    public BigDecimal getAmount() { return amount; }
    public boolean isExempt() { return exempt; }
}
