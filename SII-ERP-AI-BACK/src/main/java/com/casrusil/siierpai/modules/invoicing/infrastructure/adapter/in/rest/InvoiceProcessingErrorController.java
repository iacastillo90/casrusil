package com.casrusil.siierpai.modules.invoicing.infrastructure.adapter.in.rest;

import com.casrusil.siierpai.modules.invoicing.application.service.InvoiceProcessingErrorService;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceProcessingError;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Documentos que un proceso automático no pudo registrar (B06), de la empresa de la
 * sesión. La empresa sale siempre de {@link CompanyContext}.
 */
@RestController
@RequestMapping("/api/v1/invoices/processing-errors")
@PreAuthorize("hasAnyRole('ADMIN','ACCOUNTANT','AUDITOR')")
public class InvoiceProcessingErrorController {

    private final InvoiceProcessingErrorService service;

    public InvoiceProcessingErrorController(InvoiceProcessingErrorService service) {
        this.service = service;
    }

    /** Errores sin resolver, el más reciente primero. */
    @GetMapping
    public ResponseEntity<List<ProcessingErrorDto>> open() {
        return ResponseEntity.ok(service.open(CompanyContext.requireCompanyId()).stream()
                .map(ProcessingErrorDto::from)
                .toList());
    }

    /** El usuario lo revisó y lo da por resuelto. */
    @PostMapping("/{id}/resolve")
    @PreAuthorize("hasAnyRole('ADMIN','ACCOUNTANT')")
    public ResponseEntity<Void> resolve(@PathVariable UUID id) {
        service.resolve(CompanyContext.requireCompanyId(), id);
        return ResponseEntity.noContent().build();
    }

    public record ProcessingErrorDto(UUID id, String source, String reference, String errorCode, String message,
            Instant occurredAt) {
        static ProcessingErrorDto from(InvoiceProcessingError e) {
            return new ProcessingErrorDto(e.id(), e.source(), e.reference(), e.errorCode(), e.message(),
                    e.occurredAt());
        }
    }
}
