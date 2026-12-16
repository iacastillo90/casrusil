package com.casrusil.siierpai.modules.invoicing.infrastructure.adapter.in.rest;

import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceLine;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.CreateInvoiceUseCase;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.SearchInvoicesUseCase;
import com.casrusil.siierpai.modules.invoicing.domain.service.InvoiceDispatchService;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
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
        private final com.casrusil.siierpai.modules.invoicing.application.service.InvoiceIssuanceService invoiceIssuanceService;
        private final com.casrusil.siierpai.modules.invoicing.domain.port.in.ManageInvoiceUseCase manageInvoiceUseCase;

        public InvoiceController(CreateInvoiceUseCase createInvoiceUseCase,
                        SearchInvoicesUseCase searchInvoicesUseCase,
                        InvoiceDispatchService invoiceDispatchService,
                        com.casrusil.siierpai.modules.invoicing.application.service.InvoiceIssuanceService invoiceIssuanceService,
                        com.casrusil.siierpai.modules.invoicing.domain.port.in.ManageInvoiceUseCase manageInvoiceUseCase) {
                this.invoiceIssuanceService = invoiceIssuanceService;
                this.manageInvoiceUseCase = manageInvoiceUseCase;
                this.createInvoiceUseCase = createInvoiceUseCase;
                this.searchInvoicesUseCase = searchInvoicesUseCase;
                this.invoiceDispatchService = invoiceDispatchService;
        }

        @PostMapping
        public ResponseEntity<Invoice> createInvoice(@Valid @RequestBody CreateInvoiceRequest request) {
                CompanyId companyId = CompanyContext.requireCompanyId();
                // Folio desde el CAF y emisor desde la empresa cuando no vienen; si sale de un
                // borrador, la factura y el borrador "emitido" se guardan juntos.
                return ResponseEntity.ok(invoiceIssuanceService.issue(companyId,
                                new com.casrusil.siierpai.modules.invoicing.application.service.InvoiceIssuanceService.IssueCommand(
                                                InvoiceType.fromCode(request.tipoDte()),
                                                request.folio(),
                                                request.rutEmisor(),
                                                request.razonSocialEmisor(),
                                                request.rutReceptor(),
                                                request.razonSocialReceptor(),
                                                request.fechaEmision(),
                                                request.montoNeto(),
                                                request.montoIva(),
                                                request.montoTotal(),
                                                request.lines().stream().map(this::mapLine).collect(Collectors.toList()),
                                                request.draftId())));
        }

        @GetMapping
        public ResponseEntity<List<Invoice>> getInvoices() {
                CompanyId companyId = CompanyContext.requireCompanyId();
                return ResponseEntity.ok(searchInvoicesUseCase.getInvoicesByCompany(companyId));
        }

        /** Detalle de una factura de la empresa; una de otra empresa responde 404. */
        @GetMapping("/{id}")
        public ResponseEntity<Invoice> getInvoice(@PathVariable UUID id) {
                return ResponseEntity.ok(manageInvoiceUseCase.getInvoice(id));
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
         * DTO de creación de factura con validaciones.
         * Todos los campos obligatorios generan errores 400 claros si se omiten.
         */
        public record CreateInvoiceRequest(
                        @NotNull(message = "El tipo de DTE es obligatorio")
                        @Min(value = 33, message = "Tipo DTE mínimo es 33 (Factura Afecta)")
                        @Max(value = 112, message = "Tipo DTE máximo es 112")
                        Integer tipoDte,

                        /** Opcional: si no viene, se toma el siguiente folio del CAF. */
                        @Positive(message = "El folio debe ser un número positivo")
                        Long folio,

                        /** Opcional: si no viene, es el RUT de la empresa. */
                        @Pattern(regexp = "^\\d{1,8}-[\\dkK]$", message = "Formato de RUT inválido (ej: 12345678-9)")
                        String rutEmisor,

                        @Pattern(regexp = "^\\d{1,8}-[\\dkK]$", message = "Formato de RUT receptor inválido")
                        String rutReceptor,

                        /** Opcional: si no viene, es la razón social de la empresa. */
                        @Size(max = 100, message = "Razón social máxima de 100 caracteres")
                        String razonSocialEmisor,

                        @Size(max = 100, message = "Razón social del receptor máxima de 100 caracteres")
                        String razonSocialReceptor,

                        @NotNull(message = "La fecha de emisión es obligatoria")
                        LocalDate fechaEmision,

                        @NotNull(message = "El monto total es obligatorio")
                        @DecimalMin(value = "0.0", inclusive = false, message = "El monto total debe ser mayor a 0")
                        BigDecimal montoTotal,

                        @NotNull(message = "El monto neto es obligatorio")
                        @DecimalMin(value = "0.0", inclusive = false, message = "El monto neto debe ser mayor a 0")
                        BigDecimal montoNeto,

                        @NotNull(message = "El monto IVA es obligatorio")
                        @DecimalMin(value = "0.0", message = "El monto IVA no puede ser negativo")
                        BigDecimal montoIva,

                        @NotNull(message = "Las líneas de la factura son obligatorias")
                        @Size(min = 1, message = "Debe incluir al menos una línea de detalle")
                        List<InvoiceLineRequest> lines,

                        /** Borrador del que sale la factura (opcional): queda marcado como emitido. */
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

                        @NotNull @DecimalMin(value = "0.0", inclusive = false)
                        BigDecimal totalAmount) {
        }
}
