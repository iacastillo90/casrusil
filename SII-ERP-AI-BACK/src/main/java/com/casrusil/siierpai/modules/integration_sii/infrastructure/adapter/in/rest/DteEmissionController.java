package com.casrusil.siierpai.modules.integration_sii.infrastructure.adapter.in.rest;

import com.casrusil.siierpai.modules.integration_sii.application.service.DteEmissionService;
import com.casrusil.siierpai.modules.integration_sii.domain.model.DteEmission;
import com.casrusil.siierpai.modules.integration_sii.domain.service.DteDocumentService;
import com.casrusil.siierpai.modules.integration_sii.domain.service.DtePdfService;
import com.casrusil.siierpai.modules.integration_sii.infrastructure.adapter.in.rest.dto.DteEmissionRequest;
import com.casrusil.siierpai.modules.integration_sii.infrastructure.adapter.in.rest.dto.DteEmissionResponse;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.ManageInvoiceUseCase;
import jakarta.validation.Valid;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Emisión de DTE y descarga de su XML y PDF.
 *
 * <ul>
 * <li>{@code POST /api/v1/sii/dte/emit} — emite un DTE (33, 34, 39, 41, 52, 56,
 * 61). Exige el encabezado {@code Idempotency-Key}: reintentar con la misma
 * clave devuelve el mismo documento (200, {@code replayed=true}) sin consumir
 * otro folio; la primera emisión responde 201.</li>
 * <li>{@code GET /api/v1/sii/dte/{invoiceId}/xml} — XML del DTE con su timbre,
 * tal como se emitió (sin la firma del certificado, que se agrega al
 * enviar).</li>
 * <li>{@code GET /api/v1/sii/dte/{invoiceId}/pdf} — representación impresa con
 * el timbre PDF417.</li>
 * </ul>
 *
 * <p>
 * La empresa sale siempre del JWT ({@code CompanyContext}).
 * </p>
 */
@RestController
@RequestMapping("/api/v1/sii/dte")
@PreAuthorize("hasAnyRole('ADMIN','SALES','ACCOUNTANT')")
public class DteEmissionController {

    public static final String IDEMPOTENCY_HEADER = "Idempotency-Key";
    public static final String REPLAYED_HEADER = "Idempotent-Replayed";

    private final DteEmissionService emissionService;
    private final DteDocumentService documentService;
    private final DtePdfService pdfService;
    private final ManageInvoiceUseCase manageInvoiceUseCase;

    public DteEmissionController(DteEmissionService emissionService, DteDocumentService documentService,
            DtePdfService pdfService, ManageInvoiceUseCase manageInvoiceUseCase) {
        this.emissionService = emissionService;
        this.documentService = documentService;
        this.pdfService = pdfService;
        this.manageInvoiceUseCase = manageInvoiceUseCase;
    }

    @PostMapping("/emit")
    public ResponseEntity<DteEmissionResponse> emit(
            @RequestHeader(value = IDEMPOTENCY_HEADER, required = false) String idempotencyKey,
            @Valid @RequestBody DteEmissionRequest request) {
        DteEmissionService.EmissionResult result = emissionService.emit(idempotencyKey, request.toCommand());
        return ResponseEntity.status(result.replayed() ? HttpStatus.OK : HttpStatus.CREATED)
                .header(REPLAYED_HEADER, String.valueOf(result.replayed()))
                .body(DteEmissionResponse.from(result));
    }

    @GetMapping("/{invoiceId}/xml")
    public ResponseEntity<byte[]> xml(@PathVariable UUID invoiceId) {
        // getInvoice filtra por la empresa del JWT: la de otra empresa responde 404.
        Invoice invoice = manageInvoiceUseCase.getInvoice(invoiceId);
        DteEmission document = documentService.ensureDocument(invoice);
        byte[] body = ("<?xml version=\"1.0\" encoding=\"ISO-8859-1\"?>" + document.dteXml())
                .getBytes(StandardCharsets.ISO_8859_1);
        return ResponseEntity.ok()
                .contentType(new MediaType("application", "xml", StandardCharsets.ISO_8859_1))
                .header(HttpHeaders.CONTENT_DISPOSITION, attachment(invoice, "xml"))
                .body(body);
    }

    @GetMapping("/{invoiceId}/pdf")
    public ResponseEntity<byte[]> pdf(@PathVariable UUID invoiceId) {
        Invoice invoice = manageInvoiceUseCase.getInvoice(invoiceId);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, attachment(invoice, "pdf"))
                .body(pdfService.render(invoice));
    }

    private static String attachment(Invoice invoice, String extension) {
        return ContentDisposition.attachment()
                .filename("DTE_" + invoice.getType().getCode() + "_" + invoice.getFolio() + "." + extension)
                .build().toString();
    }
}
