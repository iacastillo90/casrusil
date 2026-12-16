package com.casrusil.siierpai.modules.sso.infrastructure.web;

import com.casrusil.siierpai.modules.sso.application.service.CompanyManagementService;
import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.sso.domain.model.CompanyVerificationStatus;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Revisión de empresas por el operador de la plataforma (solo ADMIN de las empresas listadas en
 * {@code app.platform.admin-company-ids}).
 *
 * <p>Antes de aprobar se revisa: RUT válido, declaración de facultades, correo corporativo y,
 * si hace falta, contacto con el representante legal. Aprobar habilita subir el certificado,
 * firmar documentos y consultar al SII.</p>
 */
@RestController
@RequestMapping("/api/v1/platform/companies")
@PreAuthorize("hasRole('ADMIN') and @platformAccess.isPlatformCompany()")
public class PlatformCompanyController {

    /** Dominios de correo gratuito: no prueban vínculo con la empresa, así que se marcan. */
    private static final List<String> FREE_EMAIL_DOMAINS = List.of(
            "gmail.com", "hotmail.com", "outlook.com", "live.com", "yahoo.com", "yahoo.es", "icloud.com",
            "protonmail.com", "proton.me", "gmx.com");

    private final CompanyManagementService companyService;

    public PlatformCompanyController(CompanyManagementService companyService) {
        this.companyService = companyService;
    }

    public record CompanyReview(UUID id, String rut, String razonSocial, String email, boolean corporateEmail,
            String website, String phoneNumber, Instant createdAt, Instant authorityDeclaredAt,
            LocalDate activityStartDate, CompanyVerificationStatus verificationStatus, String verificationNote,
            Instant verifiedAt) {

        static CompanyReview from(Company c) {
            return new CompanyReview(c.getId().getValue(), c.getRut(), c.getRazonSocial(), c.getEmail(),
                    isCorporateEmail(c.getEmail()), c.getWebsite(), c.getPhoneNumber(), c.getCreatedAt(),
                    c.getAuthorityDeclaredAt(), c.getActivityStartDate(), c.getVerificationStatus(),
                    c.getVerificationNote(), c.getVerifiedAt());
        }
    }

    public record ReviewRequest(@Size(max = 500) String note) {
    }

    /** Por defecto lista las pendientes; {@code status=ALL} lista todas. */
    @GetMapping
    public List<CompanyReview> list(@RequestParam(defaultValue = "PENDING") String status) {
        CompanyVerificationStatus filter = "ALL".equalsIgnoreCase(status)
                ? null
                : CompanyVerificationStatus.valueOf(status.toUpperCase(Locale.ROOT));
        return companyService.findByVerificationStatus(filter).stream().map(CompanyReview::from).toList();
    }

    @PostMapping("/{id}/verify")
    public CompanyReview verify(@PathVariable UUID id, @RequestBody(required = false) ReviewRequest request) {
        return CompanyReview.from(companyService.verifyCompany(new CompanyId(id),
                request != null ? request.note() : null));
    }

    @PostMapping("/{id}/reject")
    public CompanyReview reject(@PathVariable UUID id, @RequestBody ReviewRequest request) {
        return CompanyReview.from(companyService.rejectCompany(new CompanyId(id), request.note()));
    }

    static boolean isCorporateEmail(String email) {
        if (email == null || !email.contains("@")) {
            return false;
        }
        String domain = email.substring(email.indexOf('@') + 1).toLowerCase(Locale.ROOT);
        return !FREE_EMAIL_DOMAINS.contains(domain);
    }
}
