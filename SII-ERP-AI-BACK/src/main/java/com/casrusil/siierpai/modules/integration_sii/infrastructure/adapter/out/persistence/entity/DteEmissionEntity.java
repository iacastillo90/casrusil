package com.casrusil.siierpai.modules.integration_sii.infrastructure.adapter.out.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Emisión de un DTE: clave de idempotencia + XML con timbre tal como se emitió.
 */
@Entity
@Table(name = "dte_emissions", schema = "integration_sii")
public class DteEmissionEntity {

    @Id
    private UUID id;

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    @Column(name = "idempotency_key", nullable = false, length = 100)
    private String idempotencyKey;

    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;

    @Column(name = "invoice_id")
    private UUID invoiceId;

    @Column(name = "tipo_dte", nullable = false)
    private Integer tipoDte;

    @Column(name = "folio")
    private Long folio;

    @Column(name = "status", nullable = false, length = 16)
    private String status;

    @Column(name = "dte_xml", columnDefinition = "TEXT")
    private String dteXml;

    @Column(name = "ted_xml", columnDefinition = "TEXT")
    private String tedXml;

    @Column(name = "extras_json", columnDefinition = "TEXT")
    private String extrasJson;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected DteEmissionEntity() {
    }

    public DteEmissionEntity(UUID id, UUID companyId, String idempotencyKey, String requestHash, UUID invoiceId,
            Integer tipoDte, Long folio, String status, String dteXml, String tedXml, String extrasJson,
            Instant createdAt, Instant updatedAt) {
        this.id = id;
        this.companyId = companyId;
        this.idempotencyKey = idempotencyKey;
        this.requestHash = requestHash;
        this.invoiceId = invoiceId;
        this.tipoDte = tipoDte;
        this.folio = folio;
        this.status = status;
        this.dteXml = dteXml;
        this.tedXml = tedXml;
        this.extrasJson = extrasJson;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public UUID getId() { return id; }
    public UUID getCompanyId() { return companyId; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public String getRequestHash() { return requestHash; }
    public UUID getInvoiceId() { return invoiceId; }
    public Integer getTipoDte() { return tipoDte; }
    public Long getFolio() { return folio; }
    public String getStatus() { return status; }
    public String getDteXml() { return dteXml; }
    public String getTedXml() { return tedXml; }
    public String getExtrasJson() { return extrasJson; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
