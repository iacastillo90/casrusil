package com.casrusil.siierpai.modules.treasury.application.service;

import com.casrusil.siierpai.modules.accounting.application.service.DefaultAccountResolver;
import com.casrusil.siierpai.modules.accounting.application.service.DefaultAccountRole;
import com.casrusil.siierpai.modules.accounting.domain.model.Account;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountConstants;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountType;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.model.EntryType;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountRepository;
import com.casrusil.siierpai.modules.accounting.domain.service.AccountingEntryService;
import com.casrusil.siierpai.modules.accounting.infrastructure.seed.ChileanChartOfAccountsSeeder;
import com.casrusil.siierpai.modules.treasury.domain.model.CashMovementType;
import com.casrusil.siierpai.modules.treasury.domain.model.CashTransaction;
import com.casrusil.siierpai.modules.treasury.infrastructure.persistence.entity.CashTransactionEntity;
import com.casrusil.siierpai.modules.treasury.infrastructure.persistence.repository.CashTransactionJpaRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Movimientos de caja y su asiento.
 *
 * <p>El asiento depende del tipo ({@link CashMovementType}), decisión del contador
 * (auditoría v5):</p>
 * <ul>
 * <li>TRASPASO_BANCO: D Caja / H Banco (o al revés si el monto es negativo). No toca
 * cuentas de resultado ni el F29.</li>
 * <li>INGRESO: D Caja / H 4299 Ingresos por clasificar (cuenta transitoria). Antes iba
 * directo a 4201 Otros ingresos. Una categoría específica (SALES) conserva su cuenta.</li>
 * <li>EGRESO: D 5299 Gastos por clasificar (o la cuenta de la categoría) / H Caja, sin
 * cambios.</li>
 * </ul>
 * <p>Los movimientos ya registrados no se tocan.</p>
 */
@Service
public class CashManagementService {

    /** Categorías con cuenta propia; el resto ("OTHER", vacía) es genérica. */
    private static final Set<String> SPECIFIC_INCOME_CATEGORIES = Set.of("SALES");

    private final AccountingEntryService accountingEntryService;
    private final CashTransactionJpaRepository cashTransactionRepository;
    private final DefaultAccountResolver accountResolver;
    private final AccountRepository accountRepository;

    public CashManagementService(AccountingEntryService accountingEntryService,
            CashTransactionJpaRepository cashTransactionRepository,
            DefaultAccountResolver accountResolver,
            AccountRepository accountRepository) {
        this.accountingEntryService = accountingEntryService;
        this.cashTransactionRepository = cashTransactionRepository;
        this.accountResolver = accountResolver;
        this.accountRepository = accountRepository;
    }

    /**
     * Movimientos de caja de una empresa, más recientes primero.
     *
     * @param companyId empresa
     * @return movimientos registrados
     */
    public List<CashTransaction> listCashTransactions(CompanyId companyId) {
        return cashTransactionRepository.findByCompanyIdOrderByDateDesc(companyId.value()).stream()
                .map(this::toDomain)
                .toList();
    }

    private CashTransaction toDomain(CashTransactionEntity entity) {
        return new CashTransaction(
                entity.getId(),
                CompanyId.fromString(entity.getCompanyId().toString()),
                entity.getDate(),
                entity.getDescription(),
                entity.getAmount(),
                entity.getReference(),
                entity.getCategory(),
                entity.getCurrency(),
                entity.getExchangeRate(),
                entity.getMovementType() == null ? null : CashMovementType.valueOf(entity.getMovementType()));
    }

    /**
     * Registra el movimiento y su asiento. Si el movimiento no trae tipo, se deduce del
     * signo del monto (positivo = INGRESO, negativo = EGRESO).
     *
     * @throws IllegalArgumentException si el tipo no existe o no calza con el signo
     */
    @Transactional
    public void recordCashTransaction(CashTransaction transaction) {
        CashMovementType type = CashMovementType.resolve(
                transaction.getType() == null ? null : transaction.getType().name(), transaction.getAmount());

        // 1. Persistir el movimiento de caja, con su tipo.
        cashTransactionRepository.save(new CashTransactionEntity(
                transaction.getId(),
                transaction.getCompanyId().value(),
                transaction.getDate(),
                transaction.getDescription(),
                transaction.getAmount(),
                transaction.getReference(),
                transaction.getCategory(),
                transaction.getCurrency(),
                transaction.getExchangeRate(),
                type.name()));

        // 2. Asiento según el tipo.
        createAccountingEntry(transaction, type);
    }

    private void createAccountingEntry(CashTransaction transaction, CashMovementType type) {
        CompanyId companyId = transaction.getCompanyId();
        List<AccountingEntryLine> lines = new ArrayList<>();
        String cashAccount = accountResolver.resolve(companyId, DefaultAccountRole.CASH);
        String currency = " (" + transaction.getCurrency() + ")";

        BigDecimal converted = transaction.getAmount().multiply(transaction.getExchangeRate());
        BigDecimal abs = converted.abs();
        boolean intoCash = converted.signum() > 0;

        switch (type) {
            case TRASPASO_BANCO -> {
                String bank = ensureAccount(companyId, AccountConstants.BANCO, "Banco", AccountType.ASSET,
                        "Banco cuenta corriente");
                if (intoCash) {
                    lines.add(AccountingEntryLine.debit(cashAccount, "Caja: traspaso desde el banco" + currency, abs));
                    lines.add(AccountingEntryLine.credit(bank, "Banco: traspaso a caja", abs));
                } else {
                    lines.add(AccountingEntryLine.debit(bank, "Banco: depósito desde caja", abs));
                    lines.add(AccountingEntryLine.credit(cashAccount, "Caja: depósito en el banco" + currency, abs));
                }
            }
            case INGRESO -> {
                String credit = isSpecific(transaction.getCategory())
                        ? accountResolver.resolveCategory(companyId, transaction.getCategory(), false)
                        : ensureAccount(companyId, AccountConstants.INGRESOS_POR_CLASIFICAR,
                                "Ingresos por Clasificar", AccountType.REVENUE,
                                "Ingresos de caja pendientes de clasificación (cuenta transitoria)");
                lines.add(AccountingEntryLine.debit(cashAccount, "Caja: ingreso" + currency, abs));
                lines.add(AccountingEntryLine.credit(credit, "Ingreso de caja", abs));
            }
            case EGRESO -> {
                String debit = accountResolver.resolveCategory(companyId, transaction.getCategory(), true);
                lines.add(AccountingEntryLine.debit(debit, "Egreso de caja", abs));
                lines.add(AccountingEntryLine.credit(cashAccount, "Caja: egreso" + currency, abs));
            }
        }

        // El asiento lleva la fecha del movimiento de caja (no la de hoy): un
        // movimiento registrado con fecha pasada cae en su período contable.
        AccountingEntry entry = new AccountingEntry(
                companyId,
                transaction.getDate(),
                transaction.getDescription(),
                transaction.getId().toString(),
                "CASH",
                null,
                null,
                null,
                null,
                "POSTED",
                lines,
                EntryType.NORMAL);

        accountingEntryService.recordEntry(entry);
    }

    private static boolean isSpecific(String category) {
        return category != null && SPECIFIC_INCOME_CATEGORIES.contains(category.trim().toUpperCase());
    }

    /** Devuelve el código si la cuenta existe; si no, siembra el plan estándar o la crea. */
    private String ensureAccount(CompanyId companyId, String code, String name, AccountType type,
            String description) {
        if (accountRepository.findByCode(companyId, code).isPresent()) {
            return code;
        }
        ChileanChartOfAccountsSeeder.seedAccountsForCompany(companyId, accountRepository);
        if (accountRepository.findByCode(companyId, code).isEmpty()) {
            accountRepository.save(new Account(companyId, code, name, type, description));
        }
        return code;
    }
}
