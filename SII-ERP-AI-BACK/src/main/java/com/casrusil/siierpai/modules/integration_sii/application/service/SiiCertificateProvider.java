package com.casrusil.siierpai.modules.integration_sii.application.service;

import com.casrusil.siierpai.modules.integration_sii.domain.model.SiiCertificate;
import com.casrusil.siierpai.modules.integration_sii.infrastructure.crypto.Pkcs12Handler;
import com.casrusil.siierpai.modules.sso.application.service.CompanyCertificateService;
import com.casrusil.siierpai.modules.sso.domain.exception.CertificateNotFoundException;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Único punto para obtener el certificado con que se autentica y firma ante el SII
 * una empresa (A36).
 *
 * <p>
 * Primero usa el certificado que la empresa subió en Onboarding (guardado por
 * empresa). Solo si no tiene uno, y si {@code sii.certificate.global-fallback=true}
 * y hay un {@code sii.certificate.path} configurado, usa ese certificado compartido
 * (solo para pruebas locales con {@code dummy.p12}). Por omisión es {@code false}:
 * un certificado compartido firma a nombre de una sola persona para todas las
 * empresas.
 * </p>
 */
@Component
public class SiiCertificateProvider {

    private static final Logger log = LoggerFactory.getLogger(SiiCertificateProvider.class);

    private final CompanyCertificateService companyCertificateService;
    private final Pkcs12Handler pkcs12Handler;
    private final String defaultCertPath;
    private final String defaultCertPassword;
    private final boolean globalFallback;

    public SiiCertificateProvider(CompanyCertificateService companyCertificateService,
            Pkcs12Handler pkcs12Handler,
            @Value("${sii.certificate.path:}") String defaultCertPath,
            @Value("${sii.certificate.password:}") String defaultCertPassword,
            @Value("${sii.certificate.global-fallback:false}") boolean globalFallback) {
        this.companyCertificateService = companyCertificateService;
        this.pkcs12Handler = pkcs12Handler;
        this.defaultCertPath = defaultCertPath;
        this.defaultCertPassword = defaultCertPassword;
        this.globalFallback = globalFallback;
    }

    /**
     * Certificado de la empresa (o el compartido si está habilitado), o vacío si no hay ninguno.
     */
    public Optional<SiiCertificate> find(CompanyId companyId) {
        Optional<SiiCertificate> own = companyCertificateService.load(companyId);
        if (own.isPresent()) {
            return own;
        }
        if (globalFallbackAvailable()) {
            log.warn("La empresa {} no tiene certificado propio; se usa el certificado compartido "
                    + "(sii.certificate.global-fallback=true).", companyId);
            return Optional.of(pkcs12Handler.loadCertificate(defaultCertPath, defaultCertPassword));
        }
        return Optional.empty();
    }

    /**
     * Igual que {@link #find} pero exige que exista.
     *
     * @throws CertificateNotFoundException (422, CERTIFICATE_NOT_FOUND) si no hay certificado
     */
    public SiiCertificate require(CompanyId companyId) {
        return find(companyId).orElseThrow(CertificateNotFoundException::new);
    }

    private boolean globalFallbackAvailable() {
        return globalFallback && defaultCertPath != null && !defaultCertPath.isBlank();
    }
}
