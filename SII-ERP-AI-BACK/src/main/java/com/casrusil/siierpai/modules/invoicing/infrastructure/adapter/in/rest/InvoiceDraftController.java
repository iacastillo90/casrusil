package com.casrusil.siierpai.modules.invoicing.infrastructure.adapter.in.rest;

import com.casrusil.siierpai.modules.invoicing.application.service.InvoiceDraftService;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceDraft;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceDraftLine;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Borradores de factura creados al aceptar cotizaciones (D12), de la empresa de la sesión.
 *
 * <p>La emisión no está aquí: se hace con {@code POST /api/v1/invoices} y el campo
 * {@code draftId} ("Revisar y emitir").</p>
 */
@RestController
@RequestMapping("/api/v1/invoices/drafts")
@PreAuthorize("hasAnyRole('ADMIN','SALES','ACCOUNTANT')")
public class InvoiceDraftController {

    private final InvoiceDraftService service;

    public InvoiceDraftController(InvoiceDraftService service) {
        this.service = service;
    }

    /** Borradores de la empresa. {@code status} opcional: PENDIENTE, EMITIDO o DESCARTADO. */
    @GetMapping
    public ResponseEntity<List<InvoiceDraftDto>> list(@RequestParam(required = false) String status) {
        String normalized = status == null || status.isBlank() ? null : status.trim().toUpperCase(Locale.ROOT);
        return ResponseEntity.ok(service.list(CompanyContext.requireCompanyId(), normalized).stream()
                .map(InvoiceDraftDto::from)
                .toList());
    }

    @GetMapping("/{id}")
    public ResponseEntity<InvoiceDraftDto> get(@PathVariable UUID id) {
        return ResponseEntity.ok(InvoiceDraftDto.from(service.get(CompanyContext.requireCompanyId(), id)));
    }

    @PostMapping("/{id}/discard")
    public ResponseEntity<InvoiceDraftDto> discard(@PathVariable UUID id) {
        return ResponseEntity.ok(InvoiceDraftDto.from(service.discard(CompanyContext.requireCompanyId(), id)));
    }

    public record InvoiceDraftDto(UUID id, UUID quoteId, int tipoDte, String receiverRut, String receiverName,
            BigDecimal netAmount, BigDecimal exemptAmount, BigDecimal taxAmount, BigDecimal totalAmount,
            String status, UUID invoiceId, Instant createdAt, Instant emittedAt, List<LineDto> lines) {

        static InvoiceDraftDto from(InvoiceDraft d) {
            return new InvoiceDraftDto(d.getId(), d.getQuoteId(), d.getType().getCode(), d.getReceiverRut(),
                    d.getReceiverName(), d.getNetAmount(), d.getExemptAmount(), d.getTaxAmount(),
                    d.getTotalAmount(), d.getStatus(), d.getInvoiceId(), d.getCreatedAt(), d.getEmittedAt(),
                    d.getLines().stream().map(LineDto::from).toList());
        }
    }

    public record LineDto(int lineNumber, String description, BigDecimal quantity, BigDecimal unitPrice,
            BigDecimal amount, boolean exempt) {
        static LineDto from(InvoiceDraftLine l) {
            return new LineDto(l.lineNumber(), l.description(), l.quantity(), l.unitPrice(), l.amount(),
                    l.exempt());
        }
    }
}
