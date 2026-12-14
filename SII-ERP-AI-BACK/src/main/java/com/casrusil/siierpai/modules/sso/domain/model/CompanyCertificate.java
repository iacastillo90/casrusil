package com.casrusil.siierpai.modules.sso.domain.model;

import jakarta.persistence.Column;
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

    @Column(name = "certificate_data", nullable = false)
    private byte[] certificateData;

    @Column(name = "password", nullable = false)
    private String password;

    @Column(name = "valid_until")
    private LocalDate validUntil;

    /**
     * RUT del titular del certificado: la persona natural que firma (representante
     * legal o firmante autorizado). Es el RutEnvia de la carátula del EnvioDTE. Puede
     * ser distinto del RUT de la empresa.
     */
    @Column(name = "signer_rut", length = 12)
    private String signerRut;

    /** Nombre del titular (CN del certificado), solo para mostrar. */
    @Column(name = "signer_name")
    private String signerName;

    public CompanyCertificate() {
    }

    public CompanyCertificate(UUID id, UUID companyId, byte[] certificateData, String password, LocalDate validUntil) {
        this.id = id;
        this.companyId = companyId;
        this.certificateData = certificateData;
        this.password = password;
        this.validUntil = validUntil;
    }

    public CompanyCertificate(UUID id, UUID companyId, byte[] certificateData, String password, LocalDate validUntil,
            String signerRut, String signerName) {
        this(id, companyId, certificateData, password, validUntil);
        this.signerRut = signerRut;
        this.signerName = signerName;
    }

    public UUID getId() {
        return id;
    }

    public UUID getCompanyId() {
        return companyId;
    }

    @com.fasterxml.jackson.annotation.JsonIgnore // C6: nunca se serializa hacia afuera
    public byte[] getCertificateData() {
        return certificateData;
    }

    @com.fasterxml.jackson.annotation.JsonIgnore // C6: nunca se serializa hacia afuera
    public String getPassword() {
        return password;
    }

    public LocalDate getValidUntil() {
        return validUntil;
    }

    public String getSignerRut() {
        return signerRut;
    }

    public String getSignerName() {
        return signerName;
    }
}
