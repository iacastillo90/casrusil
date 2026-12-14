package com.casrusil.siierpai.modules.invoicing.application.service;

import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceDraft;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceDraftLine;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.CreateInvoiceUseCase;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceDraftRepository;
import com.casrusil.siierpai.shared.domain.exception.ConflictException;
import com.casrusil.siierpai.shared.domain.exception.ErrorCodes;
import com.casrusil.siierpai.shared.domain.exception.ResourceNotFoundException;
import com.casrusil.siierpai.shared.domain.exception.UnprocessableEntityException;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Borradores de factura desde cotizaciones aceptadas (D12).
 *
 * <p>El borrador no emite: no pide folio, no va al SII y no genera asiento. Solo
 * {@link #emit} crea la factura, y lo hace a través de {@link CreateInvoiceUseCase} (el
 * mismo camino de "Revisar y emitir", con folio del CAF e idempotencia), marcando el
 * borrador como emitido en la misma transacción.</p>
 */
@Service
public class InvoiceDraftService {

    private static final Logger log = LoggerFactory.getLogger(InvoiceDraftService.class);

    private final InvoiceDraftRepository drafts;
    private final CreateInvoiceUseCase createInvoiceUseCase;
    private final Clock clock;

    @org.springframework.beans.factory.annotation.Autowired
    public InvoiceDraftService(InvoiceDraftRepository drafts, CreateInvoiceUseCase createInvoiceUseCase) {
        this(drafts, createInvoiceUseCase, Clock.systemUTC());
    }

    InvoiceDraftService(InvoiceDraftRepository drafts, CreateInvoiceUseCase createInvoiceUseCase, Clock clock) {
        this.drafts = drafts;
        this.createInvoiceUseCase = createInvoiceUseCase;
        this.clock = clock;
    }

    /** Datos de una línea de cotización, sin depender del modelo de CRM. */
    public record QuoteLineData(String description, java.math.BigDecimal quantity, java.math.BigDecimal unitPrice,
            boolean exempt) {
    }

    /**
     * Crea el borrador de una cotización aceptada. Idempotente: si la cotización ya tiene
     * borrador, lo devuelve sin crear otro.
     */
    @Transactional
    public InvoiceDraft createFromQuote(CompanyId companyId, UUID quoteId, String clientRut, String clientName,
            List<QuoteLineData> quoteLines) {
        var existing = drafts.findByCompanyAndQuote(companyId, quoteId);
        if (existing.isPresent()) {
            return existing.get();
        }
        List<InvoiceDraftLine> lines = new java.util.ArrayList<>();
        int number = 1;
        for (QuoteLineData line : quoteLines == null ? List.<QuoteLineData>of() : quoteLines) {
            // Precio NETO heredado tal cual: no se reconvierte ni se le descuenta IVA.
            lines.add(InvoiceDraftLine.of(number++, line.description(), line.quantity(), line.unitPrice(),
                    line.exempt()));
        }
        InvoiceDraft draft = InvoiceDraft.fromQuote(companyId, quoteId, clientRut, clientName, lines,
                Instant.now(clock));
        InvoiceDraft saved = drafts.save(draft);
        log.info("Borrador de factura {} (DTE {}) creado desde la cotización {}", saved.getId(),
                saved.getType().getCode(), quoteId);
        return saved;
    }

    @Transactional(readOnly = true)
    public List<InvoiceDraft> list(CompanyId companyId, String status) {
        return drafts.findByCompany(companyId, status);
    }

    @Transactional(readOnly = true)
    public InvoiceDraft get(CompanyId companyId, UUID id) {
        return drafts.findByCompanyAndId(companyId, id)
                .orElseThrow(() -> new ResourceNotFoundException("Borrador de factura no encontrado"));
    }

    @Transactional
    public InvoiceDraft discard(CompanyId companyId, UUID id) {
        InvoiceDraft draft = lockPending(companyId, id);
        draft.discard();
        return drafts.save(draft);
    }

    /**
     * Emite la factura del borrador. El documento a emitir es el que el usuario revisó en
     * "Revisar y emitir" (puede haber ajustado líneas o receptor), pero su tipo debe
     * corresponder a las líneas: 34 solo si todas son exentas.
     *
     * @param allLinesExempt si todas las líneas del documento revisado son exentas
     */
    @Transactional
    public Invoice emit(CompanyId companyId, UUID draftId, Invoice invoice, boolean allLinesExempt) {
        InvoiceDraft draft = lockPending(companyId, draftId);
        InvoiceType expected = allLinesExempt
                ? InvoiceType.FACTURA_NO_AFECTA_O_EXENTA_ELECTRONICA
                : InvoiceType.FACTURA_ELECTRONICA;
        if (invoice.getType() != expected) {
            throw new UnprocessableEntityException("El borrador se emite como " + expected.getDescription()
                    + " (" + expected.getCode() + "): "
                    + (allLinesExempt ? "todas las líneas son exentas." : "hay líneas afectas a IVA."))
                    .withErrorCode(ErrorCodes.INVOICE_DRAFT_TYPE_MISMATCH);
        }
        Invoice saved = createInvoiceUseCase.createInvoice(invoice);
        draft.markEmitted(saved.getId(), Instant.now(clock));
        drafts.save(draft);
        log.info("Borrador {} emitido como DTE {} folio {}", draftId, saved.getType().getCode(), saved.getFolio());
        return saved;
    }

    private InvoiceDraft lockPending(CompanyId companyId, UUID id) {
        InvoiceDraft draft = drafts.findByCompanyAndIdForUpdate(companyId, id)
                .orElseThrow(() -> new ResourceNotFoundException("Borrador de factura no encontrado"));
        if (InvoiceDraft.STATUS_EMITTED.equals(draft.getStatus())) {
            throw new ConflictException(ErrorCodes.INVOICE_DRAFT_ALREADY_EMITTED,
                    "Este borrador ya se emitió. Revisa el documento en Facturas.");
        }
        if (InvoiceDraft.STATUS_DISCARDED.equals(draft.getStatus())) {
            throw new ConflictException(ErrorCodes.INVOICE_DRAFT_DISCARDED, "Este borrador se descartó.");
        }
        return draft;
    }
}
