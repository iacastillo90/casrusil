package com.casrusil.siierpai.modules.integration_sii.domain.service;

import com.casrusil.siierpai.modules.integration_sii.domain.exception.DteNotImplementedException;
import com.casrusil.siierpai.modules.integration_sii.domain.model.DteEmission;
import com.casrusil.siierpai.modules.integration_sii.domain.model.DteSendResult;
import com.casrusil.siierpai.modules.integration_sii.domain.model.SiiCertificate;
import com.casrusil.siierpai.modules.integration_sii.domain.model.SiiToken;
import com.casrusil.siierpai.modules.integration_sii.domain.port.out.SiiTokenRepository;
import com.casrusil.siierpai.modules.integration_sii.infrastructure.adapter.out.rest.SiiUploadClient;
import com.casrusil.siierpai.modules.integration_sii.infrastructure.crypto.Pkcs12Handler;
import com.casrusil.siierpai.modules.integration_sii.infrastructure.crypto.XmlDsigSigner;
import com.casrusil.siierpai.modules.integration_sii.infrastructure.xml.DteXmlBuilder;
import com.casrusil.siierpai.modules.integration_sii.infrastructure.xml.EnvioDteBuilder;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.sso.application.service.CompanyCertificateService;
import com.casrusil.siierpai.modules.sso.domain.exception.CertificateNotFoundException;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Envía un DTE al SII: firma el XML ya timbrado, lo empaqueta en el sobre del
 * tipo que corresponde, firma el sobre y lo sube.
 *
 * <ul>
 * <li>Facturas, notas y guías: {@code EnvioDTE} por el servicio DTEUpload.</li>
 * <li>Boletas 39/41: el SII las recibe por un servicio REST propio (instructivo
 * de emisión de boleta electrónica, 28/10/2021; documentación OAS en
 * {@code https://www4c.sii.cl/bolcoreinternetui/api/}). Esa documentación no
 * se pudo consultar desde una fuente oficial accesible, por lo que el envío
 * responde 501 en vez de inventar el contrato.</li>
 * </ul>
 *
 * <p>
 * Un documento que ya tiene Track ID no se vuelve a subir: se devuelve el
 * Track ID existente.
 * </p>
 */
@Service
public class DteSenderService {

    private static final Logger logger = LoggerFactory.getLogger(DteSenderService.class);

    private final XmlDsigSigner xmlDsigSigner;
    private final SiiTokenRepository tokenRepository;
    private final Pkcs12Handler pkcs12Handler;
    private final EnvioDteBuilder envioDteBuilder;
    private final SiiUploadClient siiUploadClient;
    private final DteEmissionValidator dteEmissionValidator;
    private final CompanyCertificateService companyCertificateService;
    private final DteDocumentService dteDocumentService;

    @Value("${sii.certificate.path:}")
    private String defaultCertPath;

    @Value("${sii.certificate.password:}")
    private String defaultCertPassword;

    /** Fecha de la resolución SII del emisor (AAAA-MM-DD). En certificación, la de la autorización de pruebas. */
    @Value("${sii.resolucion.fecha:}")
    private String resolucionFecha;

    /** Número de resolución SII del emisor (0 en certificación). */
    @Value("${sii.resolucion.numero:}")
    private String resolucionNumero;

    public DteSenderService(
            XmlDsigSigner xmlDsigSigner,
            SiiTokenRepository tokenRepository,
            Pkcs12Handler pkcs12Handler,
            EnvioDteBuilder envioDteBuilder,
            SiiUploadClient siiUploadClient,
            DteEmissionValidator dteEmissionValidator,
            CompanyCertificateService companyCertificateService,
            DteDocumentService dteDocumentService) {
        this.xmlDsigSigner = xmlDsigSigner;
        this.tokenRepository = tokenRepository;
        this.pkcs12Handler = pkcs12Handler;
        this.envioDteBuilder = envioDteBuilder;
        this.siiUploadClient = siiUploadClient;
        this.dteEmissionValidator = dteEmissionValidator;
        this.companyCertificateService = companyCertificateService;
        this.dteDocumentService = dteDocumentService;
    }

    /**
     * Envía un documento al SII.
     *
     * @return resultado real del SII, con el Track ID si se recibió
     * @throws DteNotImplementedException si es una boleta (501)
     */
    public DteSendResult sendInvoice(Invoice invoice, CompanyId companyId) {
        if (invoice.getType().isBoleta()) {
            throw new DteNotImplementedException("El envío de boletas (39/41) al SII no está implementado: "
                    + "usan un servicio REST propio cuyo contrato no se pudo confirmar en una fuente oficial. "
                    + "La boleta queda emitida y timbrada; su XML y PDF están disponibles.");
        }
        if (invoice.getSiiTrackId() != null && !invoice.getSiiTrackId().isBlank()) {
            return new DteSendResult(true, invoice.getSiiTrackId(), "El DTE " + invoice.getFolio()
                    + " ya fue enviado al SII (Track ID " + invoice.getSiiTrackId() + "); no se reenvía.");
        }

        // Falla con 422 antes de tocar certificado o SII.
        dteEmissionValidator.validate(invoice);

        logger.info("Sending DTE {} #{} to SII for company {}", invoice.getType().getCode(), invoice.getFolio(),
                companyId);
        try {
            DteEmission document = dteDocumentService.ensureDocument(invoice);

            SiiCertificate certificate = loadCertificateForCompany(companyId);
            String signedDte = xmlDsigSigner.signXml(document.dteXml(), DteXmlBuilder.documentId(invoice),
                    certificate);

            String rutEmisor = invoice.getIssuerRut();
            String rutEnvia = certificate.rut() != null && !certificate.rut().isBlank() ? certificate.rut() : rutEmisor;
            EnvioDteBuilder.Caratula caratula = new EnvioDteBuilder.Caratula(rutEmisor, rutEnvia,
                    resolucionFecha(), resolucionNumero());
            String envioXml = envioDteBuilder.wrap(
                    List.of(new EnvioDteBuilder.SignedDte(invoice.getType().getCode(), signedDte)), caratula);
            String signedEnvioXml = xmlDsigSigner.signXml(envioXml, "SetDoc", certificate);

            SiiToken token = tokenRepository.findByCompanyId(companyId)
                    .orElseThrow(() -> new IllegalStateException(
                            "No hay token del SII para la empresa. Autentícate primero."));
            if (!token.isValid()) {
                throw new IllegalStateException("El token del SII expiró; se renovará automáticamente.");
            }

            String trackId = siiUploadClient.uploadEnvioDte(token.token(), signedEnvioXml, rutEnvia, rutEmisor);
            logger.info("DTE #{} sent. Track ID: {}", invoice.getFolio(), trackId);
            return new DteSendResult(true, trackId,
                    "DTE " + invoice.getFolio() + " enviado. Track ID: " + trackId);
        } catch (Exception e) {
            logger.error("Failed to send DTE #{} to SII: {}", invoice.getFolio(), e.getMessage(), e);
            String detail = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            return new DteSendResult(false, null, "No se pudo enviar el DTE " + invoice.getFolio() + ": " + detail);
        }
    }

    private LocalDate resolucionFecha() {
        if (resolucionFecha == null || resolucionFecha.isBlank()) {
            throw new IllegalStateException("Falta configurar la fecha de resolución SII del emisor (sii.resolucion.fecha)");
        }
        try {
            return LocalDate.parse(resolucionFecha.trim());
        } catch (DateTimeException e) {
            throw new IllegalStateException("sii.resolucion.fecha debe tener formato AAAA-MM-DD");
        }
    }

    private int resolucionNumero() {
        if (resolucionNumero == null || resolucionNumero.isBlank()) {
            throw new IllegalStateException("Falta configurar el número de resolución SII del emisor (sii.resolucion.numero)");
        }
        try {
            return Integer.parseInt(resolucionNumero.trim());
        } catch (NumberFormatException e) {
            throw new IllegalStateException("sii.resolucion.numero debe ser un número");
        }
    }

    private SiiCertificate loadCertificateForCompany(CompanyId companyId) {
        Optional<SiiCertificate> stored = companyCertificateService.load(companyId);
        if (stored.isPresent()) {
            return stored.get();
        }
        if (defaultCertPath != null && !defaultCertPath.isEmpty()) {
            logger.warn("Using default fallback certificate for company {} (Not configured in DB)", companyId);
            return pkcs12Handler.loadCertificate(defaultCertPath, defaultCertPassword);
        }
        throw new CertificateNotFoundException("No SII certificate found for company " + companyId);
    }
}
