package com.casrusil.siierpai.modules.compliance.infrastructure.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "company_tax_settings")
public class CompanyTaxSettingsEntity {

    @Id
    @Column(name = "company_id")
    private UUID companyId;

    @Column(name = "tax_regime", nullable = false, length = 30)
    private String taxRegime;

    @Column(name = "ppm_rate", precision = 6, scale = 3)
    private BigDecimal ppmRate;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected CompanyTaxSettingsEntity() {
    }

    public CompanyTaxSettingsEntity(UUID companyId, String taxRegime, BigDecimal ppmRate, Instant updatedAt) {
        this.companyId = companyId;
        this.taxRegime = taxRegime;
        this.ppmRate = ppmRate;
        this.updatedAt = updatedAt;
    }

    public UUID getCompanyId() { return companyId; }
    public String getTaxRegime() { return taxRegime; }
    public BigDecimal getPpmRate() { return ppmRate; }
    public Instant getUpdatedAt() { return updatedAt; }
}
