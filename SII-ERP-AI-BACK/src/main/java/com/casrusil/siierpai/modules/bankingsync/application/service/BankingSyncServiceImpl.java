package com.casrusil.siierpai.modules.bankingsync.application.service;

import com.casrusil.siierpai.modules.accounting.domain.model.AccountConstants;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountMovement;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.accounting.domain.service.AccountingEntryService;
import com.casrusil.siierpai.modules.bankingsync.domain.model.BankConnection;
import com.casrusil.siierpai.modules.bankingsync.domain.model.BankTransaction;
import com.casrusil.siierpai.modules.bankingsync.domain.port.in.BankingSyncUseCase;
import com.casrusil.siierpai.modules.bankingsync.domain.port.out.BankConnectionRepository;
import com.casrusil.siierpai.modules.bankingsync.domain.port.out.BankTransactionRepository;
import com.casrusil.siierpai.modules.bankingsync.domain.port.out.OpenBankingClient;
import com.casrusil.siierpai.modules.bankingsync.domain.service.BankStatementCsvParser;
import com.casrusil.siierpai.shared.domain.exception.ResourceNotFoundException;
import com.casrusil.siierpai.shared.domain.exception.UnprocessableEntityException;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.context.TenantGuard;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Conciliación bancaria con movimientos reales (ronda P4).
 *
 * <p>Los movimientos vienen del banco (sincronización por open banking) o de
 * la cartola que el usuario importa en CSV. Antes, "sincronizar" inventaba dos
 * movimientos fijos por banco; eso se eliminó y los que ya existían quedaron
 * marcados como simulados (V15) y ocultos.</p>
 */
@Service
public class BankingSyncServiceImpl implements BankingSyncUseCase {

    private static final int MATCH_WINDOW_DAYS = 5;

    private final BankConnectionRepository connectionRepository;
    private final BankTransactionRepository transactionRepository;
    private final OpenBankingClient openBankingClient;
    private final AccountingEntryService accountingEntryService;
    private final AccountingEntryRepository accountingEntryRepository;

    public BankingSyncServiceImpl(BankConnectionRepository connectionRepository,
            BankTransactionRepository transactionRepository,
            OpenBankingClient openBankingClient,
            AccountingEntryService accountingEntryService,
            AccountingEntryRepository accountingEntryRepository) {
        this.connectionRepository = connectionRepository;
        this.transactionRepository = transactionRepository;
        this.openBankingClient = openBankingClient;
        this.accountingEntryService = accountingEntryService;
        this.accountingEntryRepository = accountingEntryRepository;
    }

    @Override
    @Transactional
    public BankConnection connectBank(CompanyId companyId, String bankName, String accountNumber) {
        if (bankName == null || bankName.isBlank() || accountNumber == null || accountNumber.isBlank()) {
            throw new UnprocessableEntityException("Indica el banco y el número de cuenta");
        }
        BankConnection connection = BankConnection.create(companyId, bankName.trim(), accountNumber.trim());
        return connectionRepository.save(connection);
    }

    @Override
    public List<BankConnection> getConnections(CompanyId companyId) {
        return connectionRepository.findByCompanyId(companyId);
    }

    @Override
    @Transactional
    public ImportResult syncTransactions(CompanyId companyId) {
        List<BankConnection> connections = connectionRepository.findByCompanyId(companyId);
        if (connections.isEmpty()) {
            throw new UnprocessableEntityException(
                    "No hay bancos conectados. Conecta una cuenta o importa la cartola en CSV.");
        }
        if (!openBankingClient.isConfigured()) {
            throw new UnprocessableEntityException("La sincronización automática con el banco no está configurada "
                    + "en este servidor. Importa la cartola en CSV desde Conciliación bancaria.");
        }
        int imported = 0;
        int duplicates = 0;
        for (BankConnection conn : connections) {
            List<BankTransaction> fetched = openBankingClient.fetchTransactions(companyId, conn.getBankName(),
                    conn.getAccountNumber());
            for (BankTransaction tx : fetched) {
                if (transactionRepository.existsByCompanyAndAccountAndTransactionId(companyId,
                        conn.getAccountNumber(), tx.getTransactionId())) {
                    duplicates++;
                    continue;
                }
                transactionRepository.save(BankTransaction.create(companyId, conn.getBankName(),
                        conn.getAccountNumber(), tx.getTransactionId(), tx.getTransactionDate(),
                        tx.getDescription(), tx.getAmount(), BankTransaction.SOURCE_SYNC));
                imported++;
            }
            conn.setLastSync(LocalDateTime.now().toString());
            connectionRepository.save(conn);
        }
        return new ImportResult(imported, duplicates, summary(imported, duplicates));
    }

    @Override
    @Transactional
    public ImportResult importStatement(CompanyId companyId, String bankName, String accountNumber,
            String csvContent) {
        if (bankName == null || bankName.isBlank() || accountNumber == null || accountNumber.isBlank()) {
            throw new UnprocessableEntityException("Indica el banco y el número de cuenta de la cartola");
        }
        String bank = bankName.trim();
        String account = accountNumber.trim();
        int imported = 0;
        int duplicates = 0;
        for (BankStatementCsvParser.Row row : BankStatementCsvParser.parse(csvContent)) {
            if (transactionRepository.existsByCompanyAndAccountAndTransactionId(companyId, account,
                    row.transactionId())) {
                duplicates++;
                continue;
            }
            transactionRepository.save(BankTransaction.create(companyId, bank, account, row.transactionId(),
                    row.date().atStartOfDay(), row.description(), row.amount(), BankTransaction.SOURCE_IMPORT));
            imported++;
        }
        return new ImportResult(imported, duplicates, summary(imported, duplicates));
    }

    private static String summary(int imported, int duplicates) {
        if (imported == 0 && duplicates == 0) {
            return "El banco no informó movimientos nuevos.";
        }
        return imported + " movimientos nuevos" + (duplicates > 0 ? ", " + duplicates + " ya estaban cargados" : "")
                + ".";
    }

    @Override
    public List<BankTransaction> getTransactions(CompanyId companyId) {
        return transactionRepository.findByCompanyId(companyId).stream()
                .filter(tx -> !tx.isSimulated())
                .sorted(Comparator.comparing(BankTransaction::getTransactionDate).reversed())
                .toList();
    }

    @Override
    public List<MatchCandidate> findMatches(UUID transactionId) {
        BankTransaction tx = requireReal(transactionId);
        LocalDate date = tx.getTransactionDate().toLocalDate();
        BigDecimal amount = tx.getAmount().abs();
        boolean inflow = tx.getAmount().signum() > 0;
        List<AccountMovement> movements = accountingEntryService.getLedger(tx.getCompanyId(),
                AccountConstants.BANCO, date.minusDays(MATCH_WINDOW_DAYS), date.plusDays(MATCH_WINDOW_DAYS));
        return movements.stream()
                .filter(m -> (inflow ? nz(m.debit()) : nz(m.credit())).compareTo(amount) == 0)
                .sorted(Comparator.comparingLong(m -> Math.abs(m.date().toEpochDay() - date.toEpochDay())))
                .map(m -> new MatchCandidate(m.entryId(), m.date(), m.gloss(), amount))
                .toList();
    }

    @Override
    @Transactional
    public void reconcileTransaction(UUID transactionId) {
        reconcileTransaction(transactionId, null);
    }

    @Override
    @Transactional
    public void reconcileTransaction(UUID transactionId, UUID accountingEntryId) {
        BankTransaction tx = requireReal(transactionId);
        if (accountingEntryId != null
                && accountingEntryRepository.findById(tx.getCompanyId(), accountingEntryId).isEmpty()) {
            throw new ResourceNotFoundException("Asiento no encontrado");
        }
        tx.markAsReconciled(accountingEntryId);
        transactionRepository.save(tx);
    }

    @Override
    @Transactional
    public void ignoreTransaction(UUID transactionId) {
        BankTransaction tx = requireReal(transactionId);
        tx.markAsIgnored();
        transactionRepository.save(tx);
    }

    /** Movimiento de la empresa actual; los simulados se tratan como inexistentes. */
    private BankTransaction requireReal(UUID transactionId) {
        BankTransaction tx = TenantGuard.requireOwned(transactionRepository.findById(transactionId),
                BankTransaction::getCompanyId, "Movimiento bancario");
        if (tx.isSimulated()) {
            throw new ResourceNotFoundException("Movimiento bancario no encontrado");
        }
        return tx;
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
