package com.casrusil.siierpai.modules.integration_sii.domain.service;

import com.casrusil.siierpai.modules.integration_sii.application.service.SiiCertificateProvider;
import com.casrusil.siierpai.modules.integration_sii.domain.exception.DteNotImplementedException;
import com.casrusil.siierpai.modules.sso.domain.exception.CertificateNotFoundException;
import com.casrusil.siierpai.shared.domain.exception.ErrorCodes;
import com.casrusil.siierpai.modules.integration_sii.domain.model.DteEmission;
import com.casrusil.siierpai.modules.integration_sii.domain.model.DteExtras;
import com.casrusil.siierpai.modules.integration_sii.domain.model.DteSendResult;
import com.casrusil.siierpai.modules.integration_sii.domain.model.SiiCertificate;
import com.casrusil.siierpai.modules.integration_sii.domain.model.SiiToken;
import com.casrusil.siierpai.modules.integration_sii.domain.port.out.SiiTokenRepository;
import com.casrusil.siierpai.modules.integration_sii.infrastructure.adapter.out.rest.SiiUploadClient;
import com.casrusil.siierpai.modules.integration_sii.infrastructure.crypto.XmlDsigSigner;
import com.casrusil.siierpai.modules.integration_sii.infrastructure.xml.EnvioDteBuilder;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DteSenderServiceTest {

    @Mock private XmlDsigSigner xmlDsigSigner;
    @Mock private SiiTokenRepository tokenRepository;
    @Mock private EnvioDteBuilder envioDteBuilder;
    @Mock private SiiUploadClient siiUploadClient;
    @Mock private DteEmissionValidator validator;
    @Mock private SiiCertificateProvider certificateProvider;
    @Mock private DteDocumentService documentService;

    private DteSenderService service;
    private final CompanyId companyId = CompanyId.random();
    private final SiiCertificate certificate = new SiiCertificate(null, null, "12345678-5",
            Instant.now().minusSeconds(60), Instant.now().plusSeconds(3600));

    @BeforeEach
    void setUp() {
        service = new DteSenderService(xmlDsigSigner, tokenRepository, envioDteBuilder,
                siiUploadClient, validator, certificateProvider, documentService);
        ReflectionTestUtils.setField(service, "resolucionFecha", "2014-08-22");
        ReflectionTestUtils.setField(service, "resolucionNumero", "0");
        when(certificateProvider.require(companyId)).thenReturn(certificate);
        when(xmlDsigSigner.signXml(anyString(), anyString(), any(SiiCertificate.class))).thenReturn("<Signed/>");
        when(envioDteBuilder.wrap(any(), any())).thenReturn("<EnvioDTE/>");
    }

    @Test
    void shouldSignStoredDocumentAndUpload() {
        Invoice invoice = invoice(InvoiceType.FACTURA_ELECTRONICA);
        when(documentService.ensureDocument(invoice)).thenReturn(emission(invoice, "<DTE>guardado</DTE>"));
        when(tokenRepository.findByCompanyId(companyId))
                .thenReturn(Optional.of(new SiiToken("tok", Instant.now().plusSeconds(3600))));
        when(siiUploadClient.uploadEnvioDte(eq("tok"), anyString(), anyString(), anyString())).thenReturn("TRACK1");

        DteSendResult result = service.sendInvoice(invoice, companyId);

        assertTrue(result.success());
        assertEquals("TRACK1", result.trackId());
        // Firma el XML guardado al emitir (no uno regenerado) con el ID por tipo y folio.
        verify(xmlDsigSigner).signXml("<DTE>guardado</DTE>", "DTE_T33F123", certificate);
        // Sobre con el tipo real del documento y la carátula configurada; RutEnvia = RUT del certificado.
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<EnvioDteBuilder.SignedDte>> docs = ArgumentCaptor.forClass(List.class);
        ArgumentCaptor<EnvioDteBuilder.Caratula> caratula = ArgumentCaptor.forClass(EnvioDteBuilder.Caratula.class);
        verify(envioDteBuilder).wrap(docs.capture(), caratula.capture());
        assertEquals(33, docs.getValue().get(0).tipoDte());
        assertEquals("12345678-5", caratula.getValue().rutEnvia());
        assertEquals(LocalDate.of(2014, 8, 22), caratula.getValue().fchResol());
        verify(siiUploadClient).uploadEnvioDte("tok", "<Signed/>", "12345678-5", "76123456-7");
    }

    @Test
    void firmanteNoAutorizadoPorElSiiLlegaClaroYConCodigo() {
        // D8: no se valida "usuario autorizado" localmente; si el SII rechaza (STATUS 1) el
        // usuario recibe el motivo en español y un código estable.
        Invoice invoice = invoice(InvoiceType.FACTURA_ELECTRONICA);
        when(documentService.ensureDocument(invoice)).thenReturn(emission(invoice, "<DTE/>"));
        when(tokenRepository.findByCompanyId(companyId))
                .thenReturn(Optional.of(new SiiToken("tok", Instant.now().plusSeconds(3600))));
        when(siiUploadClient.uploadEnvioDte(anyString(), anyString(), anyString(), anyString()))
                .thenThrow(SiiUploadClient.rejection("1"));

        DteSendResult result = service.sendInvoice(invoice, companyId);

        assertFalse(result.success());
        assertEquals(ErrorCodes.SII_SENDER_NOT_AUTHORIZED, result.errorCode());
        assertTrue(result.message().contains("firmante del certificado no está autorizado"), result.message());
    }

    @Test
    void sinCertificadoFallaConCodigoYMensajeEnEspanol() {
        Invoice invoice = invoice(InvoiceType.FACTURA_ELECTRONICA);
        when(documentService.ensureDocument(invoice)).thenReturn(emission(invoice, "<DTE/>"));
        when(certificateProvider.require(companyId)).thenThrow(new CertificateNotFoundException());

        DteSendResult result = service.sendInvoice(invoice, companyId);

        assertFalse(result.success());
        assertEquals(ErrorCodes.CERTIFICATE_NOT_FOUND, result.errorCode());
        assertTrue(result.message().contains("no tiene certificado digital"), result.message());
        verify(siiUploadClient, never()).uploadEnvioDte(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void shouldFailWhenTokenNotFound() {
        Invoice invoice = invoice(InvoiceType.FACTURA_ELECTRONICA);
        when(documentService.ensureDocument(invoice)).thenReturn(emission(invoice, "<DTE/>"));
        when(tokenRepository.findByCompanyId(companyId)).thenReturn(Optional.empty());

        DteSendResult result = service.sendInvoice(invoice, companyId);

        assertFalse(result.success());
        verify(siiUploadClient, never()).uploadEnvioDte(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void shouldFailWhenTokenExpired() {
        Invoice invoice = invoice(InvoiceType.FACTURA_ELECTRONICA);
        when(documentService.ensureDocument(invoice)).thenReturn(emission(invoice, "<DTE/>"));
        when(tokenRepository.findByCompanyId(companyId))
                .thenReturn(Optional.of(new SiiToken("old", Instant.now().minusSeconds(3600))));

        assertFalse(service.sendInvoice(invoice, companyId).success());
        verify(siiUploadClient, never()).uploadEnvioDte(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void shouldFailClearlyWithoutResolution() {
        ReflectionTestUtils.setField(service, "resolucionFecha", "");
        Invoice invoice = invoice(InvoiceType.FACTURA_ELECTRONICA);
        when(documentService.ensureDocument(invoice)).thenReturn(emission(invoice, "<DTE/>"));

        DteSendResult result = service.sendInvoice(invoice, companyId);

        assertFalse(result.success());
        assertTrue(result.message().contains("sii.resolucion.fecha"), result.message());
    }

    @Test
    void boletaSendIsNotImplemented() {
        Invoice boleta = invoice(InvoiceType.BOLETA_ELECTRONICA);

        assertThrows(DteNotImplementedException.class, () -> service.sendInvoice(boleta, companyId));
        verifyNoInteractions(siiUploadClient);
    }

    @Test
    void alreadySentDocumentIsNotUploadedTwice() {
        Invoice invoice = invoice(InvoiceType.FACTURA_ELECTRONICA);
        invoice.markAsSent("TRACK-OLD", LocalDateTime.now());

        DteSendResult result = service.sendInvoice(invoice, companyId);

        assertTrue(result.success());
        assertEquals("TRACK-OLD", result.trackId());
        verifyNoInteractions(siiUploadClient, documentService);
    }

    private Invoice invoice(InvoiceType type) {
        return Invoice.create(companyId, type, 123L, "76123456-7", "76987654-3", LocalDate.now(),
                new BigDecimal("1000"), new BigDecimal("190"), new BigDecimal("1190"), Collections.emptyList())
                .withReceiverName("Receptor SpA");
    }

    private DteEmission emission(Invoice invoice, String xml) {
        return new DteEmission(UUID.randomUUID(), companyId, "k", "h", invoice.getId(),
                invoice.getType().getCode(), invoice.getFolio(), DteEmission.Status.EMITIDO, xml, "<TED/>",
                DteExtras.empty(), Instant.now());
    }
}
