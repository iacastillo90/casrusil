package com.casrusil.siierpai.modules.bankingsync.domain.port.in;

import com.casrusil.siierpai.modules.bankingsync.domain.model.BankConnection;
import com.casrusil.siierpai.modules.bankingsync.domain.model.BankTransaction;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface BankingSyncUseCase {
    BankConnection connectBank(CompanyId companyId, String bankName, String accountNumber);
    List<BankConnection> getConnections(CompanyId companyId);

    /**
     * Trae los movimientos reales de cada banco conectado. Sin bancos conectados
     * o sin el proveedor configurado responde 422; nunca inventa movimientos.
     */
    ImportResult syncTransactions(CompanyId companyId);

    /** Importa la cartola (CSV) de una cuenta. Reimportar no duplica. */
    ImportResult importStatement(CompanyId companyId, String bankName, String accountNumber, String csvContent);

    /** Movimientos reales (sincronizados o importados), sin los simulados de antes de P4. */
    List<BankTransaction> getTransactions(CompanyId companyId);

    /** Asientos de la cuenta Banco con el mismo monto en ±5 días: candidatos para conciliar. */
    List<MatchCandidate> findMatches(UUID transactionId);

    void reconcileTransaction(UUID transactionId);

    /** Concilia contra un asiento de la empresa (o sin asiento si es null). */
    void reconcileTransaction(UUID transactionId, UUID accountingEntryId);

    void ignoreTransaction(UUID transactionId);

    record ImportResult(int imported, int duplicates, String message) {
    }

    record MatchCandidate(UUID entryId, LocalDate date, String gloss, BigDecimal amount) {
    }
}
