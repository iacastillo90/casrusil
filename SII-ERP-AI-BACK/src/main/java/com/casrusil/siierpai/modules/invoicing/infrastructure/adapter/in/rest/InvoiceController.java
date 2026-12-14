package com.casrusil.siierpai.modules.invoicing.infrastructure.adapter.in.rest;

import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceLine;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.CreateInvoiceUseCase;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.GetInvoiceAuditTrailUseCase;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.ManageInvoiceUseCase;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.SearchInvoicesUseCase;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.UpdateInvoiceUseCase;
import com.casrusil.siierpai.modules.invoicing.domain.service.InvoiceDispatchService;
import com.casrusil.siierpai.modules.invoicing.infrastructure.adapter.in.rest.dto.InvoiceAuditTrailEntryDto;
import com.casrusil.siierpai.modules.invoicing.infrastructure.adapter.in.rest.dto.UpdateInvoiceRequest;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Controlador REST para la gestión de facturas electrónicas.
 * 
 * <p>
 * Permite crear, listar y enviar facturas por correo electrónico.
 * Es el punto de entrada principal para la facturación.
 * 
 * <h2>Endpoints:</h2>
 * <ul>
 * <li>{@code POST /api/v1/invoices}: Crear nueva factura.</li>
 * <li>{@code GET /api/v1/invoices}: Listar facturas de la empresa.</li>
 * <li>{@code POST /api/v1/invoices/{id}/send}: Enviar factura por email.</li>
 * </ul>
 * 
 * @see CreateInvoiceUseCase
 * @see SearchInvoicesUseCase
 * @since 1.0
 */
@RestController
@RequestMapping("/api/v1/invoices")
@PreAuthorize("hasAnyRole('ADMIN','SALES','ACCOUNTANT')")
public class InvoiceController {

        private final CreateInvoiceUseCase createInvoiceUseCase;
        private final SearchInvoicesUseCase searchInvoicesUseCase;
        private final InvoiceDispatchService invoiceDispatchService;
        private final ManageInvoiceUseCase manageInvoiceUseCase;
        private final UpdateInvoiceUseCase updateInvoiceUseCase;
        private final GetInvoiceAuditTrailUseCase getInvoiceAuditTrailUseCase;

        private final com.casrusil.siierpai.modules.sso.domain.port.in.ManageCompanyUseCase companyService;
        private final com.casrusil.siierpai.modules.invoicing.application.service.InvoiceDraftService draftService;

        public InvoiceController(CreateInvoiceUseCase createInvoiceUseCase,
                        SearchInvoicesUseCase searchInvoicesUseCase,
                        InvoiceDispatchService invoiceDispatchService,
                        ManageInvoiceUseCase manageInvoiceUseCase,
                        UpdateInvoiceUseCase updateInvoiceUseCase,
                        GetInvoiceAuditTrailUseCase getInvoiceAuditTrailUseCase,
                        com.casrusil.siierpai.modules.sso.domain.port.in.ManageCompanyUseCase companyService,
                        com.casrusil.siierpai.modules.invoicing.application.service.InvoiceDraftService draftService) {
                this.createInvoiceUseCase = createInvoiceUseCase;
                this.searchInvoicesUseCase = searchInvoicesUseCase;
                this.invoiceDispatchService = invoiceDispatchService;
                this.manageInvoiceUseCase = manageInvoiceUseCase;
                this.updateInvoiceUseCase = updateInvoiceUseCase;
                this.getInvoiceAuditTrailUseCase = getInvoiceAuditTrailUseCase;
                this.companyService = companyService;
                this.draftService = draftService;
        }

        @PostMapping
        public ResponseEntity<Invoice> createInvoice(@Valid @RequestBody CreateInvoiceRequest request) {
                CompanyId companyId = CompanyContext.requireCompanyId();
                InvoiceType type = InvoiceType.fromCode(request.tipoDte());
                // D12: en un documento exento (34/41) todo es monto exento: neto afecto 0 e IVA 0.
                // En los demás el neto afecto debe ser mayor que cero.
                if (type.isExento()) {
                        if (request.montoIva().signum() != 0) {
                                throw new com.casrusil.siierpai.modules.invoicing.domain.exception.InvalidInvoiceException(
                                                "Un documento exento no lleva IVA");
                        }
                } else if (request.montoNeto().signum() <= 0) {
                        throw new com.casrusil.siierpai.modules.invoicing.domain.exception.InvalidInvoiceException(
                                        "El monto neto debe ser mayor a 0");
                }
                // P6: el emisor es SIEMPRE la empresa de la sesión. rutEmisor y razonSocialEmisor
                // del request se ignoran (se aceptan solo por compatibilidad con el front).
                var emisor = companyService.getCompany(companyId);
                Invoice invoice = Invoice.create(
                                companyId,
                                type,
                                null, // El folio se asigna server-side desde el CAF correspondiente
                                emisor.getRut(),
                                request.rutReceptor() != null ? request.rutReceptor() : "66.666.666-6", // Fallback or
                                                                                                        // require it
                                emisor.getRazonSocial(),
                                request.fechaEmision(),
                                request.montoNeto(),
                                request.montoIva(),
                                resolveTotalAmount(request.montoTotal(), request.lines()),
                                BigDecimal.ZERO, // Fixed Asset
                                BigDecimal.ZERO, // Common Use VAT
                                Invoice.ORIGIN_MANUAL,
                                com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType.SALE, // Default to
                                                                                                           // Sale?
                                mapLines(request.lines()));

                if (request.razonSocialReceptor() != null && !request.razonSocialReceptor().isBlank()) {
                        invoice = invoice.withReceiverName(request.razonSocialReceptor().trim());
                }

                if (request.draftId() != null) {
                        // D12: "Revisar y emitir" de un borrador creado desde una cotización. Emite y
                        // marca el borrador en la misma transacción (no se puede emitir dos veces).
                        boolean allExempt = request.lines().stream()
                                        .allMatch(line -> Boolean.TRUE.equals(line.exento()));
                        return ResponseEntity.ok(draftService.emit(companyId, request.draftId(), invoice, allExempt));
                }
                return ResponseEntity.ok(createInvoiceUseCase.createInvoice(invoice));
        }

        @GetMapping
        public ResponseEntity<List<Invoice>> getInvoices() {
                CompanyId companyId = CompanyContext.requireCompanyId();
                return ResponseEntity.ok(searchInvoicesUseCase.getInvoicesByCompany(companyId));
        }

        @GetMapping("/{id}")
        public ResponseEntity<Invoice> getInvoice(@PathVariable UUID id) {
                return ResponseEntity.ok(manageInvoiceUseCase.getInvoice(id));
        }

        @PutMapping("/{id}")
        public ResponseEntity<Invoice> updateInvoice(@PathVariable UUID id,
                        @RequestBody UpdateInvoiceRequest request) {
                // P6: en una venta el emisor es la empresa; no se acepta cambiarlo desde el request.
                Invoice existing = manageInvoiceUseCase.getInvoice(id);
                UpdateInvoiceRequest effective = existing.getTransactionType()
                                == com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType.SALE
                                                ? request.withoutIssuer()
                                                : request;
                return ResponseEntity.ok(updateInvoiceUseCase.updateInvoice(id, effective.toCommand()));
        }

        @GetMapping("/{id}/audit-trail")
        public ResponseEntity<List<InvoiceAuditTrailEntryDto>> getAuditTrail(@PathVariable UUID id) {
                manageInvoiceUseCase.getInvoice(id);
                List<InvoiceAuditTrailEntryDto> entries = getInvoiceAuditTrailUseCase.getAuditTrail(id).stream()
                                .map(InvoiceAuditTrailEntryDto::from)
                                .toList();
                return ResponseEntity.ok(entries);
        }

        @PostMapping("/{id}/send")
        public ResponseEntity<Void> sendInvoice(@PathVariable UUID id, @RequestParam String email) {
                invoiceDispatchService.dispatchInvoice(id, email);
                return ResponseEntity.ok().build();
        }

        private InvoiceLine mapLine(InvoiceLineRequest line) {
                return new InvoiceLine(1, line.description(), null, line.quantity(), line.unitPrice(),
                                line.totalAmount(), "UN");
        }

        /**
         * Mapea el request del frontend al dominio, asignando lineNumber por índice
         * (no hardcodea 1) y calculando amount = quantity * unitPrice cuando el request
         * no provee totalAmount explícito.
         */
        private List<InvoiceLine> mapLines(List<InvoiceLineRequest> lines) {
                if (lines == null) {
                        return List.of();
                }
                int index = 0;
                List<InvoiceLine> result = new ArrayList<>(lines.size());
                for (InvoiceLineRequest line : lines) {
                        BigDecimal amount = line.totalAmount() != null
                                        ? line.totalAmount()
                                        : line.quantity().multiply(line.unitPrice());
                        result.add(new InvoiceLine(index + 1, line.description(), null,
                                        line.quantity(), line.unitPrice(), amount, "UN"));
                        index++;
                }
                return result;
        }

        /**
         * Resuelve el monto total de la factura. Si el request lo omite, se calcula
         * sumando los totales de las líneas (usando cantidad * precio unitario cuando
         * la línea no trae total explícito) y se redondea a escala 0 HALF_UP.
         */
        private BigDecimal resolveTotalAmount(BigDecimal requestedTotal, List<InvoiceLineRequest> lines) {
                if (requestedTotal != null) {
                        return requestedTotal;
                }
                if (lines == null) {
                        return BigDecimal.ZERO;
                }
                BigDecimal sum = lines.stream()
                                .map(line -> line.totalAmount() != null
                                                ? line.totalAmount()
                                                : line.quantity().multiply(line.unitPrice()))
                                .reduce(BigDecimal.ZERO, BigDecimal::add);
                return sum.setScale(0, RoundingMode.HALF_UP);
        }

        /**
         * DTO de creación de factura con validaciones.
         * Todos los campos obligatorios generan errores 400 claros si se omiten.
         */
        public record CreateInvoiceRequest(
                        @NotNull(message = "El tipo de DTE es obligatorio")
                        @Min(value = 33, message = "Tipo DTE mínimo es 33 (Factura Afecta)")
                        @Max(value = 112, message = "Tipo DTE máximo es 112")
                        Integer tipoDte,

                        /** Ignorado: el emisor es la empresa de la sesión (P6). Se acepta por compatibilidad. */
                        String rutEmisor,

                        @Pattern(regexp = "^\\d{1,8}-[\\dkK]$", message = "Formato de RUT receptor inválido")
                        String rutReceptor,

                        /** Ignorado: el emisor es la empresa de la sesión (P6). Se acepta por compatibilidad. */
                        String razonSocialEmisor,

                        @NotNull(message = "La fecha de emisión es obligatoria")
                        LocalDate fechaEmision,

                        @DecimalMin(value = "0.0", inclusive = false, message = "El monto total debe ser mayor a 0")
                        BigDecimal montoTotal,

                        @NotNull(message = "El monto neto es obligatorio")
                        @DecimalMin(value = "0.0", message = "El monto neto no puede ser negativo")
                        BigDecimal montoNeto,

                        @NotNull(message = "El monto IVA es obligatorio")
                        @DecimalMin(value = "0.0", message = "El monto IVA no puede ser negativo")
                        BigDecimal montoIva,

                        @NotNull(message = "Las líneas de la factura son obligatorias")
                        @Size(min = 1, message = "Debe incluir al menos una línea de detalle")
                        List<InvoiceLineRequest> lines,

                        @Size(max = 100, message = "Razón social del receptor máxima de 100 caracteres")
                        String razonSocialReceptor,

                        /** D12: borrador (desde cotización) que se emite con este documento. Opcional. */
                        UUID draftId) {
        }

        public record InvoiceLineRequest(
                        @NotBlank(message = "La descripción del ítem es obligatoria")
                        @Size(max = 80, message = "Descripción máxima de 80 caracteres")
                        String description,

                        @NotNull @DecimalMin(value = "0.0", inclusive = false)
                        BigDecimal quantity,

                        @NotNull @DecimalMin(value = "0.0", inclusive = false)
                        BigDecimal unitPrice,

                        @DecimalMin(value = "0.0", inclusive = false)
                        BigDecimal totalAmount,

                        /** D12: línea exenta de IVA (opcional; por omisión afecta). */
                        Boolean exento) {
        }
}
