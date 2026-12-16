package com.casrusil.siierpai.modules.integration_sii.infrastructure.crypto;

import com.casrusil.siierpai.modules.integration_sii.domain.model.SiiCertificate;
import com.casrusil.siierpai.modules.sso.domain.model.CompanyCertificate;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyCertificateRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.util.Optional;

/**
 * Certificado digital con el que cada empresa se autentica ante el SII.
 *
 * <p>
 * Siempre se usa el certificado que la empresa subió en /api/v1/company/certificate. El
 * certificado compartido de la configuración (sii.certificate.path) solo se usa si se habilita
 * a propósito con sii.certificate.allow-shared-fallback=true, pensado para el ambiente de
 * certificación del SII, nunca para producción con varias empresas.
 */
@Component
public class CompanySiiCertificateProvider {

    private final CompanyCertificateRepository certificateRepository;
    private final Pkcs12Handler pkcs12Handler;
    private final String sharedCertPath;
    private final String sharedCertPassword;
    private final boolean allowSharedFallback;

    public CompanySiiCertificateProvider(CompanyCertificateRepository certificateRepository,
            Pkcs12Handler pkcs12Handler,
            @Value("${sii.certificate.path:}") String sharedCertPath,
            @Value("${sii.certificate.password:}") String sharedCertPassword,
            @Value("${sii.certificate.allow-shared-fallback:false}") boolean allowSharedFallback) {
        this.certificateRepository = certificateRepository;
        this.pkcs12Handler = pkcs12Handler;
        this.sharedCertPath = sharedCertPath;
        this.sharedCertPassword = sharedCertPassword;
        this.allowSharedFallback = allowSharedFallback;
    }

    /** Estado del certificado de la empresa, sin cargar la llave privada. */
    public Status status(CompanyId companyId) {
        Optional<CompanyCertificate> own = certificateRepository.findByCompanyId(companyId.value());
        if (own.isPresent()) {
            LocalDate validUntil = own.get().getValidUntil();
            boolean expired = validUntil != null && validUntil.isBefore(LocalDate.now());
            return new Status(true, false, validUntil, expired);
        }
        return new Status(false, sharedFallbackEnabled(), null, false);
    }

    /**
     * Carga el certificado de la empresa.
     *
     * @throws IllegalStateException si la empresa no tiene certificado (409 para el cliente)
     */
    public SiiCertificate load(CompanyId companyId) {
        Optional<CompanyCertificate> own = certificateRepository.findByCompanyId(companyId.value());
        if (own.isPresent()) {
            CompanyCertificate cert = own.get();
            if (cert.getValidUntil() != null && cert.getValidUntil().isBefore(LocalDate.now())) {
                throw new IllegalStateException("El certificado digital de la empresa venció el "
                        + cert.getValidUntil() + ". Sube uno vigente en Configuración.");
            }
            try (ByteArrayInputStream in = new ByteArrayInputStream(cert.getCertificateData())) {
                return pkcs12Handler.loadCertificate(in, cert.getPassword());
            } catch (IOException e) {
                throw new IllegalStateException("No se pudo leer el certificado digital de la empresa", e);
            }
        }
        if (sharedFallbackEnabled()) {
            return pkcs12Handler.loadCertificate(sharedCertPath, sharedCertPassword);
        }
        throw new IllegalStateException(
                "La empresa no tiene certificado digital del SII. Súbelo en Configuración antes de usar el SII.");
    }

    private boolean sharedFallbackEnabled() {
        return allowSharedFallback && sharedCertPath != null && !sharedCertPath.isBlank();
    }

    /**
     * @param uploaded       la empresa subió su propio certificado
     * @param sharedFallback no hay propio, pero está habilitado el compartido de la configuración
     */
    public record Status(boolean uploaded, boolean sharedFallback, LocalDate validUntil, boolean expired) {
        public boolean usable() {
            return (uploaded && !expired) || sharedFallback;
        }
    }
}
