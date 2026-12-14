package com.casrusil.siierpai.modules.integration_sii.infrastructure.scheduler;

import com.casrusil.siierpai.modules.integration_sii.domain.model.SiiCertificate;
import com.casrusil.siierpai.modules.integration_sii.domain.model.SiiToken;
import com.casrusil.siierpai.modules.integration_sii.domain.port.in.AuthenticateSiiUseCase;
import com.casrusil.siierpai.modules.integration_sii.domain.port.out.SiiTokenRepository;
import com.casrusil.siierpai.modules.integration_sii.application.service.SiiCertificateProvider;
import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * Scheduled task to refresh SII authentication tokens for all active companies.
 * Runs every 55 minutes to ensure tokens are refreshed before 1-hour
 * expiration.
 *
 * <p>A36: cada empresa se autentica con SU certificado (el del firmante que subió en
 * Onboarding), vía {@link SiiCertificateProvider}. Una empresa sin certificado se
 * omite sin registrar un error.</p>
 */
@Component
public class TokenRefreshScheduler {

    private static final Logger logger = LoggerFactory.getLogger(TokenRefreshScheduler.class);

    private final AuthenticateSiiUseCase authenticateSiiUseCase;
    private final SiiTokenRepository tokenRepository;
    private final CompanyRepository companyRepository;
    private final SiiCertificateProvider certificateProvider;

    public TokenRefreshScheduler(
            AuthenticateSiiUseCase authenticateSiiUseCase,
            SiiTokenRepository tokenRepository,
            CompanyRepository companyRepository,
            SiiCertificateProvider certificateProvider) {
        this.authenticateSiiUseCase = authenticateSiiUseCase;
        this.tokenRepository = tokenRepository;
        this.companyRepository = companyRepository;
        this.certificateProvider = certificateProvider;
    }

    /**
     * Refresh tokens for all active companies.
     * Runs every 55 minutes (3300000 ms) to refresh before 1-hour expiration.
     */
    @Scheduled(fixedRate = 3300000, initialDelay = 60000) // 55 min, start after 1 min
    public void refreshTokens() {
        logger.info("Starting SII token refresh for all companies...");

        try {
            List<Company> activeCompanies = companyRepository.findAll();
            logger.info("Found {} companies to refresh tokens", activeCompanies.size());

            int successCount = 0;
            int failureCount = 0;
            int skippedCount = 0;

            for (Company company : activeCompanies) {
                if (!company.isActive()) {
                    logger.debug("Skipping inactive company: {}", company.getId());
                    continue;
                }

                try {
                    if (refreshTokenForCompany(company.getId())) {
                        successCount++;
                    } else {
                        skippedCount++;
                    }
                } catch (Exception e) {
                    logger.error("Failed to refresh token for company {}: {}",
                            company.getId(), e.getMessage(), e);
                    failureCount++;
                }
            }

            logger.info("Token refresh completed. Success: {}, Failures: {}, Skipped (no certificate): {}",
                    successCount, failureCount, skippedCount);

        } catch (Exception e) {
            logger.error("Error during token refresh scheduler execution: {}",
                    e.getMessage(), e);
        }
    }

    /**
     * Refresh token for a specific company with that company's own certificate.
     *
     * @return false si la empresa no tiene certificado (se omite)
     */
    private boolean refreshTokenForCompany(CompanyId companyId) {
        // Check if token exists and is still valid
        Optional<SiiToken> existingToken = tokenRepository.findByCompanyId(companyId);
        if (existingToken.isPresent() && existingToken.get().isValid()) {
            logger.debug("Token for company {} is still valid, skipping refresh", companyId);
            return true;
        }

        Optional<SiiCertificate> certificate = certificateProvider.find(companyId);
        if (certificate.isEmpty()) {
            logger.debug("Company {} has no SII certificate; token refresh skipped", companyId);
            return false;
        }

        logger.info("Refreshing token for company: {}", companyId);
        SiiToken newToken = authenticateSiiUseCase.authenticate(certificate.get());
        tokenRepository.save(companyId, newToken);
        logger.info("Token refreshed successfully for company: {}", companyId);
        return true;
    }

    /**
     * Manual trigger for token refresh (for testing or admin operations).
     */
    public void refreshAllTokensNow() {
        logger.info("Manual token refresh triggered");
        refreshTokens();
    }
}
