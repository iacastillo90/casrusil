package com.casrusil.siierpai.modules.sso.infrastructure.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Entidad JPA para empresas (Tenants).
 * 
 * <p>
 * Representa a una organización que utiliza el sistema ERP.
 * Es la raíz del modelo multi-tenant; casi todos los datos se aíslan por
 * {@code company_id}.
 * 
 * <p>
 * Contiene datos legales (RUT, Razón Social) y de estado.
 * 
 * @since 1.0
 */
@Entity
@Table(name = "companies", schema = "sso")
public class CompanyEntity {
    @Id
    private UUID id;

    @Column(nullable = false, unique = true)
    private String rut;

    @Column(name = "razon_social", nullable = false)
    private String razonSocial;

    @Column(nullable = false)
    private String email;

    @Column(name = "is_active", nullable = false)
    private boolean isActive;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "commercial_address")
    private String commercialAddress;

    @Column(name = "website")
    private String website;

    @Column(name = "phone_number")
    private String phoneNumber;

    @Column(name = "logo_url")
    private String logoUrl;

    @Column(name = "is_profile_complete", nullable = false, columnDefinition = "boolean default false")
    private boolean isProfileComplete;

    @Column(name = "verification_status", nullable = false, length = 20)
    private String verificationStatus = "PENDING";

    @Column(name = "verification_note", length = 500)
    private String verificationNote;

    @Column(name = "verified_at")
    private Instant verifiedAt;

    @Column(name = "authority_declared_at")
    private Instant authorityDeclaredAt;

    @Column(name = "activity_start_date")
    private LocalDate activityStartDate;

    public CompanyEntity() {
    }

    public CompanyEntity(UUID id, String rut, String razonSocial, String email, boolean isActive, Instant createdAt,
            String commercialAddress, String website, String phoneNumber, String logoUrl, boolean isProfileComplete) {
        this.id = id;
        this.rut = rut;
        this.razonSocial = razonSocial;
        this.email = email;
        this.isActive = isActive;
        this.createdAt = createdAt;
        this.commercialAddress = commercialAddress;
        this.website = website;
        this.phoneNumber = phoneNumber;
        this.logoUrl = logoUrl;
        this.isProfileComplete = isProfileComplete;
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public String getRut() {
        return rut;
    }

    public void setRut(String rut) {
        this.rut = rut;
    }

    public String getRazonSocial() {
        return razonSocial;
    }

    public void setRazonSocial(String razonSocial) {
        this.razonSocial = razonSocial;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public boolean isActive() {
        return isActive;
    }

    public void setActive(boolean active) {
        isActive = active;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public String getCommercialAddress() {
        return commercialAddress;
    }

    public void setCommercialAddress(String commercialAddress) {
        this.commercialAddress = commercialAddress;
    }

    public String getWebsite() {
        return website;
    }

    public void setWebsite(String website) {
        this.website = website;
    }

    public String getPhoneNumber() {
        return phoneNumber;
    }

    public void setPhoneNumber(String phoneNumber) {
        this.phoneNumber = phoneNumber;
    }

    public String getLogoUrl() {
        return logoUrl;
    }

    public void setLogoUrl(String logoUrl) {
        this.logoUrl = logoUrl;
    }

    public boolean isProfileComplete() {
        return isProfileComplete;
    }

    public void setProfileComplete(boolean profileComplete) {
        isProfileComplete = profileComplete;
    }

    public String getVerificationStatus() {
        return verificationStatus;
    }

    public void setVerificationStatus(String verificationStatus) {
        this.verificationStatus = verificationStatus;
    }

    public String getVerificationNote() {
        return verificationNote;
    }

    public void setVerificationNote(String verificationNote) {
        this.verificationNote = verificationNote;
    }

    public Instant getVerifiedAt() {
        return verifiedAt;
    }

    public void setVerifiedAt(Instant verifiedAt) {
        this.verifiedAt = verifiedAt;
    }

    public Instant getAuthorityDeclaredAt() {
        return authorityDeclaredAt;
    }

    public void setAuthorityDeclaredAt(Instant authorityDeclaredAt) {
        this.authorityDeclaredAt = authorityDeclaredAt;
    }

    public LocalDate getActivityStartDate() {
        return activityStartDate;
    }

    public void setActivityStartDate(LocalDate activityStartDate) {
        this.activityStartDate = activityStartDate;
    }
}
