package com.casrusil.siierpai.modules.integration_sii.application.service;

import com.casrusil.siierpai.modules.integration_sii.domain.model.SiiCertificate;
import com.casrusil.siierpai.modules.integration_sii.infrastructure.crypto.Pkcs12Handler;
import com.casrusil.siierpai.modules.sso.application.service.CompanyCertificateService;
import com.casrusil.siierpai.modules.sso.domain.exception.CertificateNotFoundException;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** A36: el certificado sale de la empresa; el compartido es solo un respaldo configurable. */
class SiiCertificateProviderTest {

    private CompanyCertificateService companyCertificates;
    private Pkcs12Handler pkcs12Handler;
    private final CompanyId companyId = CompanyId.random();
    private final SiiCertificate own = cert("12345678-5");
    private final SiiCertificate shared = cert("15999888-6");

    @BeforeEach
    void setUp() {
        companyCertificates = mock(CompanyCertificateService.class);
        pkcs12Handler = mock(Pkcs12Handler.class);
        when(pkcs12Handler.loadCertificate(anyString(), anyString())).thenReturn(shared);
    }

    @Test
    void usaElCertificadoDeLaEmpresaAntesQueElCompartido() {
        when(companyCertificates.load(companyId)).thenReturn(Optional.of(own));
        var provider = new SiiCertificateProvider(companyCertificates, pkcs12Handler, "/tmp/x.p12", "x", true);

        assertSame(own, provider.require(companyId));
        verify(pkcs12Handler, never()).loadCertificate(anyString(), anyString());
    }

    @Test
    void sinCertificadoPropioUsaElCompartidoSoloSiEstaHabilitado() {
        when(companyCertificates.load(companyId)).thenReturn(Optional.empty());

        var conRespaldo = new SiiCertificateProvider(companyCertificates, pkcs12Handler, "/tmp/x.p12", "x", true);
        var sinRespaldo = new SiiCertificateProvider(companyCertificates, pkcs12Handler, "/tmp/x.p12", "x", false);
        var sinRuta = new SiiCertificateProvider(companyCertificates, pkcs12Handler, "", "", true);

        assertSame(shared, conRespaldo.require(companyId));
        assertTrue(sinRespaldo.find(companyId).isEmpty());
        assertTrue(sinRuta.find(companyId).isEmpty());
        assertThrows(CertificateNotFoundException.class, () -> sinRespaldo.require(companyId));
    }

    private static SiiCertificate cert(String rut) {
        return new SiiCertificate(null, null, rut, Instant.now().minusSeconds(60), Instant.now().plusSeconds(3600));
    }
}
