package com.casrusil.siierpai.modules.invoicing.domain.model;

import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Borrador de factura: se prepara automáticamente (por ejemplo, al aceptar una cotización),
 * se revisa y edita, y recién después se emite por el flujo normal con folio del CAF, firma
 * y envío al SII. Un borrador nunca se emite solo.
 *
 * <p>Los precios de las líneas son netos; el IVA es 19 % sobre el neto, redondeado al peso.</p>
 */
public class InvoiceDraft {

    public static final BigDecimal VAT_RATE = new BigDecimal("0.19");
    public static final String SOURCE_QUOTE = "QUOTE";

    public enum Status { DRAFT, ISSUED, DISCARDED }

    public record Line(String description, BigDecimal quantity, BigDecimal unitPrice) {
        public Line {
            if (description == null || description.isBlank()) {
                throw new IllegalArgumentException("Cada línea necesita una descripción.");
            }
            if (quantity == null || quantity.signum() <= 0) {
                throw new IllegalArgumentException("La cantidad debe ser mayor que cero.");
            }
            if (unitPrice == null || unitPrice.signum() < 0) {
                throw new IllegalArgumentException("El precio no puede ser negativo.");
            }
        }

        public BigDecimal total() {
            return quantity.multiply(unitPrice).setScale(0, RoundingMode.HALF_UP);
        }
    }

    private final UUID id;
    private final CompanyId companyId;
    private final String sourceType;
    private final UUID sourceId;
    private final Instant createdAt;
    private String receiverRut;
    private String receiverName;
    private List<Line> lines;
    private Status status;
    private UUID issuedInvoiceId;

    public InvoiceDraft(UUID id, CompanyId companyId, String sourceType, UUID sourceId, Instant createdAt,
            String receiverRut, String receiverName, List<Line> lines, Status status) {
        this(id, companyId, sourceType, sourceId, createdAt, receiverRut, receiverName, lines, status, null);
    }

    public InvoiceDraft(UUID id, CompanyId companyId, String sourceType, UUID sourceId, Instant createdAt,
            String receiverRut, String receiverName, List<Line> lines, Status status, UUID issuedInvoiceId) {
        this.issuedInvoiceId = issuedInvoiceId;
        this.id = id;
        this.companyId = companyId;
        this.sourceType = sourceType;
        this.sourceId = sourceId;
        this.createdAt = createdAt;
        this.receiverRut = receiverRut;
        this.receiverName = receiverName;
        this.lines = List.copyOf(lines);
        this.status = status;
    }

    public static InvoiceDraft fromSource(CompanyId companyId, String sourceType, UUID sourceId,
            String receiverRut, String receiverName, List<Line> lines) {
        if (lines == null || lines.isEmpty()) {
            throw new IllegalArgumentException("El borrador necesita al menos una línea.");
        }
        return new InvoiceDraft(UUID.randomUUID(), companyId, sourceType, sourceId, Instant.now(),
                receiverRut, receiverName, lines, Status.DRAFT);
    }

    /** Edición antes de emitir: solo mientras siga siendo borrador. */
    public void update(String receiverRut, String receiverName, List<Line> lines) {
        requireDraft();
        if (lines == null || lines.isEmpty()) {
            throw new IllegalArgumentException("El borrador necesita al menos una línea.");
        }
        this.receiverRut = receiverRut;
        this.receiverName = receiverName;
        this.lines = List.copyOf(lines);
    }

    public void discard() {
        requireDraft();
        this.status = Status.DISCARDED;
    }

    public void markIssued() {
        markIssued(null);
    }

    /** Marca el borrador como emitido y guarda la factura que salió de él. */
    public void markIssued(UUID invoiceId) {
        requireDraft();
        this.status = Status.ISSUED;
        this.issuedInvoiceId = invoiceId;
    }

    public void requireDraft() {
        if (status != Status.DRAFT) {
            throw new IllegalStateException("El borrador ya no se puede modificar (estado " + status + ").");
        }
    }

    public BigDecimal netAmount() {
        return lines.stream().map(Line::total).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public BigDecimal taxAmount() {
        return netAmount().multiply(VAT_RATE).setScale(0, RoundingMode.HALF_UP);
    }

    public BigDecimal totalAmount() {
        return netAmount().add(taxAmount());
    }

    public UUID getId() { return id; }
    public CompanyId getCompanyId() { return companyId; }
    public String getSourceType() { return sourceType; }
    public UUID getSourceId() { return sourceId; }
    public Instant getCreatedAt() { return createdAt; }
    public String getReceiverRut() { return receiverRut; }
    public String getReceiverName() { return receiverName; }
    public List<Line> getLines() { return lines; }
    public Status getStatus() { return status; }
    public UUID getIssuedInvoiceId() { return issuedInvoiceId; }
}
