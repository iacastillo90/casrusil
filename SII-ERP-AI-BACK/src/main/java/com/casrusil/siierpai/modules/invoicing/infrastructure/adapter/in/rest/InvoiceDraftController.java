package com.casrusil.siierpai.modules.invoicing.infrastructure.adapter.in.rest;

import com.casrusil.siierpai.modules.invoicing.application.service.InvoiceDraftService;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceDraft;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Borradores de factura para revisar antes de emitir. No hay endpoint de emisión automática:
 * la factura definitiva se emite por {@code POST /api/v1/invoices} después de la revisión.
 */
@RestController
@RequestMapping("/api/v1/invoice-drafts")
@PreAuthorize("hasAnyRole('ADMIN','SALES','ACCOUNTANT')")
public class InvoiceDraftController {

    private final InvoiceDraftService service;

    public InvoiceDraftController(InvoiceDraftService service) {
        this.service = service;
    }

    @GetMapping
    public List<DraftResponse> list() {
        return service.list(CompanyContext.requireCompanyId()).stream().map(DraftResponse::of).toList();
    }

    @GetMapping("/{id}")
    public DraftResponse get(@PathVariable UUID id) {
        return DraftResponse.of(service.get(CompanyContext.requireCompanyId(), id));
    }

    @PutMapping("/{id}")
    public DraftResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateDraftRequest request) {
        List<InvoiceDraft.Line> lines = request.lines().stream()
                .map(l -> new InvoiceDraft.Line(l.description(), l.quantity(), l.unitPrice()))
                .toList();
        return DraftResponse.of(service.update(CompanyContext.requireCompanyId(), id, request.receiverRut(),
                request.receiverName(), lines));
    }

    @PostMapping("/{id}/discard")
    public DraftResponse discard(@PathVariable UUID id) {
        return DraftResponse.of(service.discard(CompanyContext.requireCompanyId(), id));
    }

    public record LineRequest(@NotBlank String description, @NotNull @Positive BigDecimal quantity,
            @NotNull @PositiveOrZero BigDecimal unitPrice) {
    }

    public record UpdateDraftRequest(@NotBlank String receiverRut, @NotBlank String receiverName,
            @NotEmpty List<@Valid LineRequest> lines) {
    }

    public record LineResponse(String description, BigDecimal quantity, BigDecimal unitPrice, BigDecimal total) {
    }

    public record DraftResponse(UUID id, String sourceType, UUID sourceId, Instant createdAt, String status,
            String receiverRut, String receiverName, List<LineResponse> lines, BigDecimal netAmount,
            BigDecimal taxAmount, BigDecimal totalAmount, UUID issuedInvoiceId) {

        static DraftResponse of(InvoiceDraft d) {
            return new DraftResponse(d.getId(), d.getSourceType(), d.getSourceId(), d.getCreatedAt(),
                    d.getStatus().name(), d.getReceiverRut(), d.getReceiverName(),
                    d.getLines().stream()
                            .map(l -> new LineResponse(l.description(), l.quantity(), l.unitPrice(), l.total()))
                            .toList(),
                    d.netAmount(), d.taxAmount(), d.totalAmount(), d.getIssuedInvoiceId());
        }
    }
}
