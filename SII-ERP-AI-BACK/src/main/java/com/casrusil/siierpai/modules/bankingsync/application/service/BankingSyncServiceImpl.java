package com.casrusil.siierpai.modules.bankingsync.application.service;

import com.casrusil.siierpai.modules.bankingsync.domain.model.BankConnection;
import com.casrusil.siierpai.modules.bankingsync.domain.model.BankTransaction;
import com.casrusil.siierpai.modules.bankingsync.domain.port.in.BankingSyncUseCase;
import com.casrusil.siierpai.modules.bankingsync.domain.port.out.BankConnectionRepository;
import com.casrusil.siierpai.modules.bankingsync.domain.port.out.BankTransactionRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
public class BankingSyncServiceImpl implements BankingSyncUseCase {

    private final BankConnectionRepository connectionRepository;
    private final BankTransactionRepository transactionRepository;
    private final com.casrusil.siierpai.modules.bankingsync.domain.port.out.OpenBankingClient openBankingClient;

    public BankingSyncServiceImpl(BankConnectionRepository connectionRepository, BankTransactionRepository transactionRepository,
            com.casrusil.siierpai.modules.bankingsync.domain.port.out.OpenBankingClient openBankingClient) {
        this.connectionRepository = connectionRepository;
        this.transactionRepository = transactionRepository;
        this.openBankingClient = openBankingClient;
    }

    @Override
    @Transactional
    public BankConnection connectBank(CompanyId companyId, String bankName, String accountNumber) {
        BankConnection connection = BankConnection.create(companyId, bankName, accountNumber);
        return connectionRepository.save(connection);
    }

    @Override
    public List<BankConnection> getConnections(CompanyId companyId) {
        return connectionRepository.findByCompanyId(companyId);
    }

    @Override
    @Transactional
    public void syncTransactions(CompanyId companyId) {
        // Antes se insertaban dos movimientos inventados en la base real en cada
        // sincronización. Ahora se usa el proveedor bancario y, si no está
        // configurado, se avisa en vez de fabricar datos.
        if (!openBankingClient.isConfigured()) {
            throw new IllegalStateException(
                    "La sincronización bancaria está desactivada: falta activar Fintoc (FINTOC_ENABLED) o su credencial.");
        }
        List<BankConnection> connections = connectionRepository.findByCompanyId(companyId);
        java.util.Set<String> known = new java.util.HashSet<>();
        for (BankTransaction existing : transactionRepository.findByCompanyId(companyId)) {
            known.add(existing.getAccountNumber() + "|" + existing.getTransactionId());
        }

        for (BankConnection conn : connections) {
            for (BankTransaction tx : openBankingClient.fetchTransactions(companyId, conn.getBankName(), conn.getAccountNumber())) {
                // Volver a sincronizar no duplica movimientos ya importados.
                if (known.add(tx.getAccountNumber() + "|" + tx.getTransactionId())) {
                    transactionRepository.save(tx);
                }
            }

            conn.setLastSync(LocalDateTime.now().toString());
            connectionRepository.save(conn);
        }
    }

    @Override
    public List<BankTransaction> getTransactions(CompanyId companyId) {
        return transactionRepository.findByCompanyId(companyId);
    }

    @Override
    @Transactional
    public void reconcileTransaction(UUID transactionId) {
        BankTransaction tx = com.casrusil.siierpai.shared.infrastructure.context.TenantGuard.requireOwned(transactionRepository.findById(transactionId),
                BankTransaction::getCompanyId, "Movimiento bancario");
        tx.markAsReconciled();
        transactionRepository.save(tx);
    }

    @Override
    @Transactional
    public void ignoreTransaction(UUID transactionId) {
        BankTransaction tx = com.casrusil.siierpai.shared.infrastructure.context.TenantGuard.requireOwned(transactionRepository.findById(transactionId),
                BankTransaction::getCompanyId, "Movimiento bancario");
        tx.markAsIgnored();
        transactionRepository.save(tx);
    }
}
