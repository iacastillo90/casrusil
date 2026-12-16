package com.casrusil.siierpai.modules.sso.domain.model;

import com.casrusil.siierpai.shared.infrastructure.crypto.EncryptedBytesConverter;
import com.casrusil.siierpai.shared.infrastructure.crypto.EncryptedStringConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "company_certificates", schema = "sso")
public class CompanyCertificate {

    @Id
    private UUID id;

    @Column(name = "company_id", nullable = false)
    private UUID companyId;

    /** Archivo PKCS#12 cifrado en reposo (AES-256-GCM). */
    @Convert(converter = EncryptedBytesConverter.class)
    @Column(name = "certificate_data", nullable = false)
    private byte[] certificateData;

    /** Clave del PKCS#12, cifrada en reposo. */
    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "password", nullable = false)
    private String password;

    @Column(name = "valid_until")
    private LocalDate validUntil;

    public CompanyCertificate() {
    }

    public CompanyCertificate(UUID id, UUID companyId, byte[] certificateData, String password, LocalDate validUntil) {
        this.id = id;
        this.companyId = companyId;
        this.certificateData = certificateData;
        this.password = password;
        this.validUntil = validUntil;
    }

    public UUID getId() {
        return id;
    }

    public UUID getCompanyId() {
        return companyId;
    }

    public byte[] getCertificateData() {
        return certificateData;
    }

    public String getPassword() {
        return password;
    }

    public LocalDate getValidUntil() {
        return validUntil;
    }
}
