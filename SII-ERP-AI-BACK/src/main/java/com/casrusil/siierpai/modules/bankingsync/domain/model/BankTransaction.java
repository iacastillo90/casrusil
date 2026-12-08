package com.casrusil.siierpai.modules.bankingsync.domain.model;

import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Movimiento de una cartola bancaria: sincronizado desde el banco (Fintoc) o
 * importado desde la cartola en CSV. Nunca se inventa.
 */
public class BankTransaction {

    /** Sincronizado con el proveedor de open banking. */
    public static final String SOURCE_SYNC = "SYNC";
    /** Importado desde la cartola (CSV). */
    public static final String SOURCE_IMPORT = "IMPORT";
    /** Generado por la sincronización simulada anterior a P4: no se muestra ni se concilia. */
    public static final String SOURCE_SIMULATED = "SIMULATED";

    private UUID id;
    private CompanyId companyId;
    private String bankName;
    private String accountNumber;
    private String transactionId; // ID provisto por Fintoc / Banco
    private LocalDateTime transactionDate;
    private String description;
    private BigDecimal amount; // Positivo (Ingreso), Negativo (Egreso)
    private String status; // UNRECONCILED, RECONCILED, IGNORED
    private String source;
    private UUID reconciledEntryId;

    public BankTransaction(UUID id, CompanyId companyId, String bankName, String accountNumber, String transactionId, LocalDateTime transactionDate, String description, BigDecimal amount, String status) {
        this(id, companyId, bankName, accountNumber, transactionId, transactionDate, description, amount, status,
                SOURCE_SYNC, null);
    }

    public BankTransaction(UUID id, CompanyId companyId, String bankName, String accountNumber,
            String transactionId, LocalDateTime transactionDate, String description, BigDecimal amount,
            String status, String source, UUID reconciledEntryId) {
        this.id = id;
        this.companyId = companyId;
        this.bankName = bankName;
        this.accountNumber = accountNumber;
        this.transactionId = transactionId;
        this.transactionDate = transactionDate;
        this.description = description;
        this.amount = amount;
        this.status = status;
        this.source = source != null ? source : SOURCE_SYNC;
        this.reconciledEntryId = reconciledEntryId;
    }

    public static BankTransaction create(CompanyId companyId, String bankName, String accountNumber, String transactionId, LocalDateTime transactionDate, String description, BigDecimal amount) {
        return create(companyId, bankName, accountNumber, transactionId, transactionDate, description, amount,
                SOURCE_SYNC);
    }

    public static BankTransaction create(CompanyId companyId, String bankName, String accountNumber,
            String transactionId, LocalDateTime transactionDate, String description, BigDecimal amount,
            String source) {
        return new BankTransaction(UUID.randomUUID(), companyId, bankName, accountNumber, transactionId,
                transactionDate, description, amount, "UNRECONCILED", source, null);
    }

    public boolean isSimulated() {
        return SOURCE_SIMULATED.equals(source);
    }

    public void markAsReconciled() {
        markAsReconciled(null);
    }

    /** Conciliado, opcionalmente contra un asiento concreto. */
    public void markAsReconciled(UUID accountingEntryId) {
        this.status = "RECONCILED";
        this.reconciledEntryId = accountingEntryId;
    }

    public void markAsIgnored() {
        this.status = "IGNORED";
    }

    public UUID getId() { return id; }
    public CompanyId getCompanyId() { return companyId; }
    public String getBankName() { return bankName; }
    public String getAccountNumber() { return accountNumber; }
    public String getTransactionId() { return transactionId; }
    public LocalDateTime getTransactionDate() { return transactionDate; }
    public String getDescription() { return description; }
    public BigDecimal getAmount() { return amount; }
    public String getStatus() { return status; }
    public String getSource() { return source; }
    public UUID getReconciledEntryId() { return reconciledEntryId; }
}
