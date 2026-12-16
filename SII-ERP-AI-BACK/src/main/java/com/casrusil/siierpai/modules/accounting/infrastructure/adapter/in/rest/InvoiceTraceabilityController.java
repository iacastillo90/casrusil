package com.casrusil.siierpai.modules.accounting.infrastructure.adapter.in.rest;

import com.casrusil.siierpai.modules.accounting.application.listener.InvoiceAccountingListener;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.PaymentStatus;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.ManageInvoiceUseCase;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Vista 360° de una factura: su asiento contable y su trazabilidad.
 *
 * <p>
 * La factura se busca siempre dentro de la empresa del usuario (una de otra empresa responde
 * 404), y los asientos se filtran por empresa y por referencia a la factura.
 */
@RestController
@PreAuthorize("hasAnyRole('ADMIN','SALES','ACCOUNTANT')")
public class InvoiceTraceabilityController {

    private final ManageInvoiceUseCase manageInvoiceUseCase;
    private final AccountingEntryRepository accountingEntryRepository;

    public InvoiceTraceabilityController(ManageInvoiceUseCase manageInvoiceUseCase,
            AccountingEntryRepository accountingEntryRepository) {
        this.manageInvoiceUseCase = manageInvoiceUseCase;
        this.accountingEntryRepository = accountingEntryRepository;
    }

    /** Asientos que generó la factura (normalmente uno). */
    @GetMapping("/api/v1/accounting/entries/by-invoice/{invoiceId}")
    public ResponseEntity<List<AccountingEntry>> entriesByInvoice(@PathVariable UUID invoiceId) {
        Invoice invoice = manageInvoiceUseCase.getInvoice(invoiceId);
        return ResponseEntity.ok(entriesOf(invoice));
    }

    /**
     * Trazabilidad de la factura armada con lo que el sistema sabe de verdad: cómo llegó, qué
     * asientos generó y su estado de pago. No inventa eventos que no quedaron registrados.
     */
    @GetMapping("/api/v1/invoices/{invoiceId}/audit-trail")
    public ResponseEntity<List<AuditTrailEntry>> auditTrail(@PathVariable UUID invoiceId) {
        Invoice invoice = manageInvoiceUseCase.getInvoice(invoiceId);
        List<AuditTrailEntry> trail = new ArrayList<>();

        boolean fromSii = Invoice.ORIGIN_SII.equals(invoice.getOrigin());
        trail.add(new AuditTrailEntry(
                invoice.getId() + "-registro",
                invoice.getDate() != null ? invoice.getDate().atStartOfDay().toString() : null,
                fromSii ? "Documento descargado desde el SII" : "Documento registrado en el ERP",
                fromSii ? "Sincronización SII" : "Usuario de la empresa",
                "Tipo " + invoice.getType().getCode() + ", folio " + invoice.getFolio()
                        + ", total $" + plain(invoice.getTotalAmount())));

        for (AccountingEntry entry : entriesOf(invoice)) {
            BigDecimal debit = entry.getLines().stream().map(AccountingEntryLine::debit)
                    .filter(java.util.Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
            trail.add(new AuditTrailEntry(
                    entry.getId().toString(),
                    entry.getEntryDate() != null ? entry.getEntryDate().atStartOfDay().toString() : null,
                    "Asiento contable generado",
                    "Sistema",
                    entry.getDescription() + " (" + entry.getLines().size() + " líneas, $" + plain(debit) + ")"));
        }

        PaymentStatus status = invoice.getStatus();
        if (status == PaymentStatus.PAID || status == PaymentStatus.CANCELLED) {
            trail.add(new AuditTrailEntry(
                    invoice.getId() + "-estado",
                    null,
                    status == PaymentStatus.PAID ? "Pago registrado" : "Documento anulado",
                    "Sistema",
                    null));
        }

        trail.sort(Comparator.comparing(AuditTrailEntry::timestamp,
                Comparator.nullsLast(Comparator.naturalOrder())));
        return ResponseEntity.ok(trail);
    }

    private List<AccountingEntry> entriesOf(Invoice invoice) {
        CompanyId companyId = CompanyContext.requireCompanyId();
        return accountingEntryRepository.findByReference(companyId, InvoiceAccountingListener.REFERENCE_TYPE,
                invoice.getId().toString());
    }

    private static String plain(BigDecimal amount) {
        return amount == null ? "0" : amount.stripTrailingZeros().toPlainString();
    }

    /** Mismo formato que espera el front (AuditTrailEntry). */
    public record AuditTrailEntry(String id, String timestamp, String action, String user, String detail) {
    }
}
