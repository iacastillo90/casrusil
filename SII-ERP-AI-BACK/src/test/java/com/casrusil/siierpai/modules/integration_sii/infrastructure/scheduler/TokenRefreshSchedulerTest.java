package com.casrusil.siierpai.modules.integration_sii.infrastructure.scheduler;

import com.casrusil.siierpai.modules.integration_sii.domain.model.SiiCertificate;
import com.casrusil.siierpai.modules.integration_sii.domain.model.SiiToken;
import com.casrusil.siierpai.modules.integration_sii.domain.port.in.AuthenticateSiiUseCase;
import com.casrusil.siierpai.modules.integration_sii.domain.port.out.SiiTokenRepository;
import com.casrusil.siierpai.modules.integration_sii.application.service.SiiCertificateProvider;
import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TokenRefreshSchedulerTest {

    @Mock
    private AuthenticateSiiUseCase authenticateSiiUseCase;

    @Mock
    private SiiTokenRepository tokenRepository;

    @Mock
    private CompanyRepository companyRepository;

    @Mock
    private SiiCertificateProvider certificateProvider;

    @Mock
    private SiiCertificate siiCertificate;

    private TokenRefreshScheduler tokenRefreshScheduler;

    @BeforeEach
    void setUp() {
        tokenRefreshScheduler = new TokenRefreshScheduler(
                authenticateSiiUseCase,
                tokenRepository,
                companyRepository,
                certificateProvider);
    }

    @Test
    void shouldRefreshTokensForAllActiveCompanies() {
        // Given
        Company activeCompany1 = createCompany(true);
        Company activeCompany2 = createCompany(true);
        List<Company> companies = Arrays.asList(activeCompany1, activeCompany2);

        SiiToken newToken = new SiiToken("new-token", Instant.now().plusSeconds(3600));

        when(companyRepository.findAll()).thenReturn(companies);
        when(tokenRepository.findByCompanyId(any(CompanyId.class))).thenReturn(Optional.empty());
        when(certificateProvider.find(any(CompanyId.class))).thenReturn(Optional.of(siiCertificate));
        when(authenticateSiiUseCase.authenticate(any(SiiCertificate.class))).thenReturn(newToken);

        // When
        tokenRefreshScheduler.refreshTokens();

        // Then
        verify(companyRepository).findAll();
        verify(authenticateSiiUseCase, times(2)).authenticate(siiCertificate);
        verify(tokenRepository, times(2)).save(any(CompanyId.class), eq(newToken));
    }

    @Test
    void shouldSkipInactiveCompanies() {
        // Given
        Company activeCompany = createCompany(true);
        Company inactiveCompany = createCompany(false);
        List<Company> companies = Arrays.asList(activeCompany, inactiveCompany);

        SiiToken newToken = new SiiToken("new-token", Instant.now().plusSeconds(3600));

        when(companyRepository.findAll()).thenReturn(companies);
        when(tokenRepository.findByCompanyId(any(CompanyId.class))).thenReturn(Optional.empty());
        when(certificateProvider.find(any(CompanyId.class))).thenReturn(Optional.of(siiCertificate));
        when(authenticateSiiUseCase.authenticate(any(SiiCertificate.class))).thenReturn(newToken);

        // When
        tokenRefreshScheduler.refreshTokens();

        // Then
        verify(authenticateSiiUseCase, times(1)).authenticate(siiCertificate);
        verify(tokenRepository, times(1)).save(any(CompanyId.class), eq(newToken));
    }

    @Test
    void shouldSkipRefreshIfTokenStillValid() {
        // Given
        Company activeCompany = createCompany(true);
        SiiToken validToken = new SiiToken("valid-token", Instant.now().plusSeconds(3600));

        when(companyRepository.findAll()).thenReturn(Collections.singletonList(activeCompany));
        when(tokenRepository.findByCompanyId(activeCompany.getId())).thenReturn(Optional.of(validToken));

        // When
        tokenRefreshScheduler.refreshTokens();

        // Then
        verify(authenticateSiiUseCase, never()).authenticate(any());
        verify(tokenRepository, never()).save(any(), any());
    }

    @Test
    void shouldRefreshExpiredToken() {
        // Given
        Company activeCompany = createCompany(true);
        SiiToken expiredToken = new SiiToken("expired-token", Instant.now().minusSeconds(3600));
        SiiToken newToken = new SiiToken("new-token", Instant.now().plusSeconds(3600));

        when(companyRepository.findAll()).thenReturn(Collections.singletonList(activeCompany));
        when(tokenRepository.findByCompanyId(activeCompany.getId())).thenReturn(Optional.of(expiredToken));
        when(certificateProvider.find(any(CompanyId.class))).thenReturn(Optional.of(siiCertificate));
        when(authenticateSiiUseCase.authenticate(siiCertificate)).thenReturn(newToken);

        // When
        tokenRefreshScheduler.refreshTokens();

        // Then
        verify(authenticateSiiUseCase).authenticate(siiCertificate);
        verify(tokenRepository).save(activeCompany.getId(), newToken);
    }

    @Test
    void shouldContinueOnFailureForOneCompany() {
        // Given
        Company company1 = createCompany(true);
        Company company2 = createCompany(true);
        List<Company> companies = Arrays.asList(company1, company2);

        SiiToken newToken = new SiiToken("new-token", Instant.now().plusSeconds(3600));

        when(companyRepository.findAll()).thenReturn(companies);
        when(tokenRepository.findByCompanyId(company1.getId())).thenReturn(Optional.empty());
        when(tokenRepository.findByCompanyId(company2.getId())).thenReturn(Optional.empty());
        when(certificateProvider.find(any(CompanyId.class))).thenReturn(Optional.of(siiCertificate));

        // First company fails, second succeeds
        when(authenticateSiiUseCase.authenticate(siiCertificate))
                .thenThrow(new RuntimeException("Authentication failed"))
                .thenReturn(newToken);

        // When
        tokenRefreshScheduler.refreshTokens();

        // Then
        verify(authenticateSiiUseCase, times(2)).authenticate(siiCertificate);
        verify(tokenRepository, times(1)).save(company2.getId(), newToken);
    }

    @Test
    void shouldHandleManualRefreshTrigger() {
        // Given
        Company activeCompany = createCompany(true);
        SiiToken newToken = new SiiToken("new-token", Instant.now().plusSeconds(3600));

        when(companyRepository.findAll()).thenReturn(Collections.singletonList(activeCompany));
        when(tokenRepository.findByCompanyId(any(CompanyId.class))).thenReturn(Optional.empty());
        when(certificateProvider.find(any(CompanyId.class))).thenReturn(Optional.of(siiCertificate));
        when(authenticateSiiUseCase.authenticate(siiCertificate)).thenReturn(newToken);

        // When
        tokenRefreshScheduler.refreshAllTokensNow();

        // Then
        verify(authenticateSiiUseCase).authenticate(siiCertificate);
        verify(tokenRepository).save(any(CompanyId.class), eq(newToken));
    }

    @Test
    void cadaEmpresaSeAutenticaConSuPropioCertificado() {
        // A36: el token de cada empresa sale del certificado de su firmante, no de uno global.
        Company companyA = createCompany(true);
        Company companyB = createCompany(true);
        SiiCertificate certA = mock(SiiCertificate.class);
        SiiCertificate certB = mock(SiiCertificate.class);
        SiiToken tokenA = new SiiToken("token-a", Instant.now().plusSeconds(3600));
        SiiToken tokenB = new SiiToken("token-b", Instant.now().plusSeconds(3600));

        when(companyRepository.findAll()).thenReturn(Arrays.asList(companyA, companyB));
        when(tokenRepository.findByCompanyId(any(CompanyId.class))).thenReturn(Optional.empty());
        when(certificateProvider.find(companyA.getId())).thenReturn(Optional.of(certA));
        when(certificateProvider.find(companyB.getId())).thenReturn(Optional.of(certB));
        when(authenticateSiiUseCase.authenticate(certA)).thenReturn(tokenA);
        when(authenticateSiiUseCase.authenticate(certB)).thenReturn(tokenB);

        tokenRefreshScheduler.refreshTokens();

        verify(tokenRepository).save(companyA.getId(), tokenA);
        verify(tokenRepository).save(companyB.getId(), tokenB);
    }

    @Test
    void empresaSinCertificadoSeOmiteSinAutenticar() {
        Company sinCertificado = createCompany(true);
        when(companyRepository.findAll()).thenReturn(Collections.singletonList(sinCertificado));
        when(tokenRepository.findByCompanyId(any(CompanyId.class))).thenReturn(Optional.empty());
        when(certificateProvider.find(sinCertificado.getId())).thenReturn(Optional.empty());

        tokenRefreshScheduler.refreshTokens();

        verify(authenticateSiiUseCase, never()).authenticate(any());
        verify(tokenRepository, never()).save(any(), any());
    }

    private Company createCompany(boolean active) {
        Company company = Company.create(
                "76123456-7",
                "Test Company",
                "test@company.cl");
        if (!active) {
            company.deactivate();
        }
        return company;
    }
}
