package com.casrusil.siierpai.modules.sso.domain.model;

import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Entidad raíz del agregado Company en el contexto de SSO/Multi-tenancy.
 * 
 * <p>
 * Representa una empresa registrada en el sistema ERP. Cada empresa es un
 * tenant
 * independiente con sus propios datos aislados (facturas, contabilidad,
 * usuarios).
 * 
 * <h2>Invariantes:</h2>
 * <ul>
 * <li>El RUT debe ser único en el sistema</li>
 * <li>El RUT debe tener formato válido chileno (ej: "76.123.456-7")</li>
 * <li>Una empresa puede estar activa o inactiva (soft delete)</li>
 * <li>El ID es inmutable una vez creado</li>
 * </ul>
 * 
 * <h2>Ciclo de vida:</h2>
 * <ol>
 * <li>Creación: {@link #create(String, String, String)}</li>
 * <li>Activación/Desactivación: {@link #activate()}, {@link #deactivate()}</li>
 * <li>Actualización: {@link #updateProfile(String, String)}</li>
 * </ol>
 * 
 * <h2>Eventos del dominio:</h2>
 * <ul>
 * <li>{@link com.casrusil.siierpai.modules.sso.domain.event.CompanyCreatedEvent}
 * - Al crear empresa</li>
 * </ul>
 * 
 * @see CompanyId
 * @see com.casrusil.siierpai.modules.sso.domain.event.CompanyCreatedEvent
 * @since 1.0
 */
public class Company {
    private final CompanyId id;
    private String rut;
    private String razonSocial;
    private String email;
    private boolean isActive;
    private final Instant createdAt;
    private String commercialAddress;
    private String website;
    private String phoneNumber;
    private String logoUrl;
    private boolean isProfileComplete;

    // Verificación de facultades sobre el RUT (ver CompanyVerificationStatus).
    private CompanyVerificationStatus verificationStatus = CompanyVerificationStatus.VERIFIED;
    private String verificationNote;
    private Instant verifiedAt;
    /** Cuándo quien registró declaró ser representante legal o estar facultado. */
    private Instant authorityDeclaredAt;
    /** Fecha de inicio de actividades ante el SII; fecha por defecto del asiento de apertura. */
    private LocalDate activityStartDate;

    public Company(CompanyId id, String rut, String razonSocial, String email, boolean isActive, Instant createdAt,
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

    /**
     * Crea una nueva empresa con los datos básicos.
     * 
     * @param rut         RUT de la empresa
     * @param razonSocial Razón social o nombre legal
     * @param email       Correo electrónico de contacto principal
     * @return Nueva instancia de Company
     */
    public static Company create(String rut, String razonSocial, String email) {
        Company company = new Company(CompanyId.generate(), rut, razonSocial, email, true, Instant.now(),
                null, null, null, null, false);
        company.verificationStatus = CompanyVerificationStatus.PENDING;
        return company;
    }

    /**
     * Registro público: la empresa queda pendiente de verificación y guarda la declaración
     * de facultades de quien la registra.
     */
    public static Company register(String rut, String razonSocial, String email) {
        Company company = create(rut, razonSocial, email);
        company.authorityDeclaredAt = Instant.now();
        return company;
    }

    /** Reconstruye el estado guardado (lo usa el adaptador de persistencia). */
    public void restoreVerification(CompanyVerificationStatus status, String note, Instant verifiedAt,
            Instant authorityDeclaredAt, LocalDate activityStartDate) {
        this.verificationStatus = status != null ? status : CompanyVerificationStatus.PENDING;
        this.verificationNote = note;
        this.verifiedAt = verifiedAt;
        this.authorityDeclaredAt = authorityDeclaredAt;
        this.activityStartDate = activityStartDate;
    }

    /** Un administrador de la plataforma revisó los antecedentes y aprueba la empresa. */
    public void verify(String note) {
        this.verificationStatus = CompanyVerificationStatus.VERIFIED;
        this.verificationNote = note;
        this.verifiedAt = Instant.now();
    }

    /** Se rechaza la verificación; el motivo es obligatorio para poder informarlo. */
    public void rejectVerification(String note) {
        if (note == null || note.isBlank()) {
            throw new IllegalArgumentException("Indica el motivo del rechazo.");
        }
        this.verificationStatus = CompanyVerificationStatus.REJECTED;
        this.verificationNote = note.trim();
        this.verifiedAt = null;
    }

    public boolean isVerified() {
        return verificationStatus == CompanyVerificationStatus.VERIFIED;
    }

    /** Fecha de inicio de actividades; no puede ser futura. */
    public void updateActivityStartDate(LocalDate date) {
        if (date != null && date.isAfter(LocalDate.now())) {
            throw new IllegalArgumentException("La fecha de inicio de actividades no puede ser futura.");
        }
        this.activityStartDate = date;
    }

    /**
     * Activa la empresa.
     * 
     * <p>
     * Una empresa activa puede acceder al sistema y realizar operaciones.
     */
    public void activate() {
        this.isActive = true;
    }

    /**
     * Desactiva la empresa (soft delete).
     * 
     * <p>
     * Una empresa desactivada no puede acceder al sistema pero sus datos
     * se mantienen para auditoría e histórico.
     */
    public void deactivate() {
        this.isActive = false;
    }

    /**
     * Actualiza el perfil de la empresa.
     */
    public void updateProfile(String razonSocial, String email, String commercialAddress, String website,
            String phoneNumber, String logoUrl) {
        this.razonSocial = razonSocial;
        this.email = email;
        this.commercialAddress = commercialAddress;
        this.website = website;
        this.phoneNumber = phoneNumber;
        if (logoUrl != null) {
            this.logoUrl = logoUrl;
        }
        checkProfileCompletion();
    }

    private void checkProfileCompletion() {
        // Consideramos completo si tiene dirección y teléfono, además de los básicos
        this.isProfileComplete = (commercialAddress != null && !commercialAddress.isBlank()) &&
                (phoneNumber != null && !phoneNumber.isBlank());
    }

    public CompanyId getId() {
        return id;
    }

    public String getRut() {
        return rut;
    }

    public String getRazonSocial() {
        return razonSocial;
    }

    public String getEmail() {
        return email;
    }

    public boolean isActive() {
        return isActive;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public String getCommercialAddress() {
        return commercialAddress;
    }

    public String getWebsite() {
        return website;
    }

    public String getPhoneNumber() {
        return phoneNumber;
    }

    public String getLogoUrl() {
        return logoUrl;
    }

    public boolean isProfileComplete() {
        return isProfileComplete;
    }

    public CompanyVerificationStatus getVerificationStatus() {
        return verificationStatus;
    }

    public String getVerificationNote() {
        return verificationNote;
    }

    public Instant getVerifiedAt() {
        return verifiedAt;
    }

    public Instant getAuthorityDeclaredAt() {
        return authorityDeclaredAt;
    }

    public LocalDate getActivityStartDate() {
        return activityStartDate;
    }
}
