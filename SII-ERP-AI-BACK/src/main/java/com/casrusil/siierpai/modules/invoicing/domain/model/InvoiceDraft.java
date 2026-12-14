package com.casrusil.siierpai.modules.invoicing.domain.model;

import com.casrusil.siierpai.modules.integration_sii.domain.service.DteTotalsCalculator;
import com.casrusil.siierpai.modules.invoicing.domain.exception.InvalidInvoiceException;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Borrador de factura creado al aceptar una cotización (D12).
 *
 * <p>Reglas del dueño (2026-12-14):</p>
 * <ul>
 * <li>Es un BORRADOR: no tiene folio, no va al SII y no genera asiento. La emisión pasa
 * por "Revisar y emitir".</li>
 * <li>Los precios son los NETOS de la cotización, sin reconvertir.</li>
 * <li>El tipo de DTE se deduce de los ítems: 34 (factura exenta) si todas las líneas son
 * exentas; 33 (factura afecta) en cualquier otro caso. Una factura 33 puede llevar líneas
 * exentas (van como monto exento, sin IVA).</li>
 * </ul>
 *
 * <p>Totales como los calcula el formulario de emisión: neto afecto redondeado a pesos,
 * IVA = 19 % del neto redondeado, total = neto + IVA + exento.</p>
 */
public class InvoiceDraft {

    public static final String STATUS_PENDING = "PENDIENTE";
    public static final String STATUS_EMITTED = "EMITIDO";
    public static final String STATUS_DISCARDED = "DESCARTADO";

    private final UUID id;
    private final CompanyId companyId;
    private final UUID quoteId;
    private final InvoiceType type;
    private final String receiverRut;
    private final String receiverName;
    private final BigDecimal netAmount;
    private final BigDecimal exemptAmount;
    private final BigDecimal taxAmount;
    private final BigDecimal totalAmount;
    private final List<InvoiceDraftLine> lines;
    private final Instant createdAt;
    private String status;
    private UUID invoiceId;
    private Instant emittedAt;

    public InvoiceDraft(UUID id, CompanyId companyId, UUID quoteId, InvoiceType type, String receiverRut,
            String receiverName, BigDecimal netAmount, BigDecimal exemptAmount, BigDecimal taxAmount,
            BigDecimal totalAmount, List<InvoiceDraftLine> lines, String status, UUID invoiceId,
            Instant createdAt, Instant emittedAt) {
        this.id = id;
        this.companyId = companyId;
        this.quoteId = quoteId;
        this.type = type;
        this.receiverRut = receiverRut;
        this.receiverName = receiverName;
        this.netAmount = netAmount;
        this.exemptAmount = exemptAmount;
        this.taxAmount = taxAmount;
        this.totalAmount = totalAmount;
        this.lines = lines == null ? List.of() : List.copyOf(lines);
        this.status = status;
        this.invoiceId = invoiceId;
        this.createdAt = createdAt;
        this.emittedAt = emittedAt;
    }

    /**
     * Borrador a partir de una cotización aceptada. Copia los precios netos tal cual y deduce
     * el tipo de DTE de las líneas.
     */
    public static InvoiceDraft fromQuote(CompanyId companyId, UUID quoteId, String receiverRut, String receiverName,
            List<InvoiceDraftLine> lines, Instant now) {
        if (companyId == null || quoteId == null) {
            throw new InvalidInvoiceException("El borrador necesita empresa y cotización");
        }
        if (receiverRut == null || receiverRut.isBlank()) {
            throw new InvalidInvoiceException("La cotización no tiene RUT del cliente");
        }
        if (lines == null || lines.isEmpty()) {
            throw new InvalidInvoiceException("La cotización no tiene líneas");
        }
        BigDecimal net = BigDecimal.ZERO;
        BigDecimal exempt = BigDecimal.ZERO;
        for (InvoiceDraftLine line : lines) {
            if (line.exempt()) {
                exempt = exempt.add(line.amount());
            } else {
                net = net.add(line.amount());
            }
        }
        net = net.setScale(0, RoundingMode.HALF_UP);
        exempt = exempt.setScale(0, RoundingMode.HALF_UP);
        BigDecimal tax = net.multiply(DteTotalsCalculator.IVA_RATE).setScale(0, RoundingMode.HALF_UP);
        BigDecimal total = net.add(tax).add(exempt);
        return new InvoiceDraft(UUID.randomUUID(), companyId, quoteId, deduceType(lines), receiverRut.trim(),
                receiverName == null || receiverName.isBlank() ? null : receiverName.trim(), net, exempt, tax,
                total, lines, STATUS_PENDING, null, now, null);
    }

    /** 34 si TODAS las líneas son exentas; 33 en cualquier otro caso (también sin líneas). */
    public static InvoiceType deduceType(List<InvoiceDraftLine> lines) {
        boolean allExempt = lines != null && !lines.isEmpty() && lines.stream().allMatch(InvoiceDraftLine::exempt);
        return allExempt ? InvoiceType.FACTURA_NO_AFECTA_O_EXENTA_ELECTRONICA : InvoiceType.FACTURA_ELECTRONICA;
    }

    public boolean isPending() {
        return STATUS_PENDING.equals(status);
    }

    public void markEmitted(UUID invoiceId, Instant at) {
        this.status = STATUS_EMITTED;
        this.invoiceId = invoiceId;
        this.emittedAt = at;
    }

    public void discard() {
        this.status = STATUS_DISCARDED;
    }

    public UUID getId() { return id; }
    public CompanyId getCompanyId() { return companyId; }
    public UUID getQuoteId() { return quoteId; }
    public InvoiceType getType() { return type; }
    public String getReceiverRut() { return receiverRut; }
    public String getReceiverName() { return receiverName; }
    public BigDecimal getNetAmount() { return netAmount; }
    public BigDecimal getExemptAmount() { return exemptAmount; }
    public BigDecimal getTaxAmount() { return taxAmount; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public List<InvoiceDraftLine> getLines() { return lines; }
    public String getStatus() { return status; }
    public UUID getInvoiceId() { return invoiceId; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getEmittedAt() { return emittedAt; }
}
