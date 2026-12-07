package com.casrusil.siierpai.modules.pos.domain.model;

import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Venta del punto de venta.
 *
 * <p>Una venta registrada ({@code COMPLETED}) ya descontó el stock, emitió su
 * boleta electrónica (DTE 39) y generó su asiento: guarda las referencias a la
 * boleta y al asiento para trazarla. {@code PENDING_SYNC} solo existe en ventas
 * antiguas, anteriores a la ronda P4.</p>
 */
public class PosTransaction {

    public static final String STATUS_COMPLETED = "COMPLETED";
    public static final String STATUS_PENDING_SYNC = "PENDING_SYNC";
    public static final String STATUS_VOIDED = "VOIDED";

    private UUID id;
    private CompanyId companyId;
    private String posTerminalId; // ID de la caja registradora
    private String cashierName;
    private LocalDateTime transactionDate;
    private BigDecimal totalAmount;
    private String paymentMethod; // CASH, CARD, TRANSFER
    private String status; // COMPLETED, VOIDED, PENDING_SYNC
    private List<PosTransactionItem> items;
    private UUID boletaInvoiceId;
    private Long boletaFolio;
    private UUID accountingEntryId;

    public PosTransaction(UUID id, CompanyId companyId, String posTerminalId, String cashierName, LocalDateTime transactionDate, String paymentMethod, String status, List<PosTransactionItem> items) {
        this(id, companyId, posTerminalId, cashierName, transactionDate, paymentMethod, status, items, null, null,
                null);
    }

    public PosTransaction(UUID id, CompanyId companyId, String posTerminalId, String cashierName,
            LocalDateTime transactionDate, String paymentMethod, String status, List<PosTransactionItem> items,
            UUID boletaInvoiceId, Long boletaFolio, UUID accountingEntryId) {
        this.id = id;
        this.companyId = companyId;
        this.posTerminalId = posTerminalId;
        this.cashierName = cashierName;
        this.transactionDate = transactionDate;
        this.paymentMethod = paymentMethod;
        this.status = status;
        this.items = items;
        this.totalAmount = calculateTotal(items);
        this.boletaInvoiceId = boletaInvoiceId;
        this.boletaFolio = boletaFolio;
        this.accountingEntryId = accountingEntryId;
    }

    public static PosTransaction create(CompanyId companyId, String posTerminalId, String cashierName, String paymentMethod, List<PosTransactionItem> items) {
        return new PosTransaction(UUID.randomUUID(), companyId, posTerminalId, cashierName, LocalDateTime.now(), paymentMethod, STATUS_PENDING_SYNC, items);
    }

    private BigDecimal calculateTotal(List<PosTransactionItem> items) {
        if (items == null) return BigDecimal.ZERO;
        return items.stream()
                .map(PosTransactionItem::getSubtotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** La venta quedó con su boleta y su asiento. */
    public void complete(UUID boletaInvoiceId, Long boletaFolio, UUID accountingEntryId) {
        this.boletaInvoiceId = boletaInvoiceId;
        this.boletaFolio = boletaFolio;
        this.accountingEntryId = accountingEntryId;
        this.status = STATUS_COMPLETED;
    }

    public void markAsCompleted() {
        this.status = STATUS_COMPLETED;
    }

    public void voidTransaction() {
        this.status = STATUS_VOIDED;
    }

    public UUID getId() { return id; }
    public CompanyId getCompanyId() { return companyId; }
    public String getPosTerminalId() { return posTerminalId; }
    public String getCashierName() { return cashierName; }
    public LocalDateTime getTransactionDate() { return transactionDate; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public String getPaymentMethod() { return paymentMethod; }
    public String getStatus() { return status; }
    public List<PosTransactionItem> getItems() { return items; }
    public UUID getBoletaInvoiceId() { return boletaInvoiceId; }
    public Long getBoletaFolio() { return boletaFolio; }
    public UUID getAccountingEntryId() { return accountingEntryId; }
}
