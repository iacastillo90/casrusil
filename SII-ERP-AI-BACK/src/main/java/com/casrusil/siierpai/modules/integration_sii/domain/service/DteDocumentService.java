package com.casrusil.siierpai.modules.integration_sii.domain.service;

import com.casrusil.siierpai.modules.integration_sii.domain.model.Caf;
import com.casrusil.siierpai.modules.integration_sii.domain.model.DteEmission;
import com.casrusil.siierpai.modules.integration_sii.domain.model.DteExtras;
import com.casrusil.siierpai.modules.integration_sii.domain.port.out.CafRepository;
import com.casrusil.siierpai.modules.integration_sii.domain.port.out.DteEmissionRepository;
import com.casrusil.siierpai.modules.integration_sii.infrastructure.crypto.TedGenerator;
import com.casrusil.siierpai.modules.integration_sii.infrastructure.xml.DteXmlBuilder;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.shared.domain.exception.UnprocessableEntityException;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Entrega el XML con timbre de un documento propio, siempre el mismo.
 *
 * <p>
 * Si el documento se emitió por {@code POST /api/v1/sii/dte/emit}, devuelve lo
 * guardado. Si se creó por el flujo anterior ({@code POST /api/v1/invoices})
 * y aún no tiene timbre, lo timbra una sola vez y lo guarda: el timbre
 * (TSTED) no debe cambiar entre el envío al SII y el PDF.
 * </p>
 */
@Service
public class DteDocumentService {

    /** Prefijo de clave para documentos timbrados fuera del flujo idempotente. */
    static final String LEGACY_KEY_PREFIX = "invoice:";

    private final DteEmissionRepository emissionRepository;
    private final CafRepository cafRepository;
    private final TedGenerator tedGenerator;
    private final DteXmlBuilder dteXmlBuilder;

    public DteDocumentService(DteEmissionRepository emissionRepository, CafRepository cafRepository,
            TedGenerator tedGenerator, DteXmlBuilder dteXmlBuilder) {
        this.emissionRepository = emissionRepository;
        this.cafRepository = cafRepository;
        this.tedGenerator = tedGenerator;
        this.dteXmlBuilder = dteXmlBuilder;
    }

    public DteEmission ensureDocument(Invoice invoice) {
        return emissionRepository.findByInvoiceId(invoice.getCompanyId(), invoice.getId())
                .filter(e -> e.status() == DteEmission.Status.EMITIDO && e.dteXml() != null)
                .orElseGet(() -> stampLegacy(invoice));
    }

    private DteEmission stampLegacy(Invoice invoice) {
        if (!invoice.isOwnEmission() || invoice.getFolio() == null) {
            // Documentos importados (RCV, CSV, XML del SII) o creados antes de marcar el
            // origen DTE_EMISSION: este sistema no les asignó folio, no se timbran.
            throw new UnprocessableEntityException("El documento tipo " + invoice.getType().getCode() + " folio "
                    + invoice.getFolio() + " no fue emitido por este sistema: no tiene timbre electrónico propio.");
        }
        String tipo = String.valueOf(invoice.getType().getCode());
        Caf caf = cafRepository.findActiveForFolio(invoice.getCompanyId(), tipo, invoice.getFolio())
                .orElseThrow(() -> new UnprocessableEntityException("No hay un CAF cargado que cubra el folio "
                        + invoice.getFolio() + " del tipo " + tipo + ": no se puede timbrar el documento."));
        LocalDateTime timestamp = LocalDateTime.now().withNano(0);
        String ted = tedGenerator.generateTedXml(invoice, caf, timestamp);
        String xml = dteXmlBuilder.buildDte(invoice, DteExtras.empty(), ted, timestamp);
        DteEmission emission = new DteEmission(UUID.randomUUID(), invoice.getCompanyId(),
                LEGACY_KEY_PREFIX + invoice.getId(), "legacy", invoice.getId(), invoice.getType().getCode(),
                invoice.getFolio(), DteEmission.Status.EMITIDO, xml, ted, DteExtras.empty(), Instant.now());
        try {
            return emissionRepository.insertReservation(emission);
        } catch (DteEmissionRepository.DuplicateIdempotencyKeyException e) {
            // Otra petición lo timbró al mismo tiempo: se usa ese.
            return emissionRepository.findByInvoiceId(invoice.getCompanyId(), invoice.getId()).orElseThrow(() -> e);
        }
    }
}
