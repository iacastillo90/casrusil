package com.casrusil.siierpai.modules.accounting.application.service;

import com.casrusil.siierpai.modules.accounting.domain.model.*;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountRepository;
import com.casrusil.siierpai.modules.accounting.domain.service.AccountingEntryService;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class OpeningBalanceService {

    static final String REFERENCE_ID = "OPENING-BAL";
    static final String REFERENCE_TYPE = "OPENING";

    private final AccountingEntryService accountingEntryService;
    private final AccountRepository accountRepository;
    private final com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository accountingEntryRepository;

    /** Para leer la fecha de inicio de actividades de la empresa; null en pruebas unitarias. */
    private final com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository companyRepository;

    public OpeningBalanceService(AccountingEntryService accountingEntryService, AccountRepository accountRepository,
            com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository accountingEntryRepository) {
        this(accountingEntryService, accountRepository, accountingEntryRepository, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public OpeningBalanceService(AccountingEntryService accountingEntryService, AccountRepository accountRepository,
            com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository accountingEntryRepository,
            com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository companyRepository) {
        this.accountingEntryService = accountingEntryService;
        this.accountRepository = accountRepository;
        this.accountingEntryRepository = accountingEntryRepository;
        this.companyRepository = companyRepository;
    }

    /**
     * Fecha por defecto del asiento de apertura: el inicio de actividades de la empresa, si está
     * registrado y es de este año o posterior; si no, la fecha de carga (hoy). Nunca una fecha
     * anterior a la existencia de la empresa. Pendiente de confirmar con el contador.
     */
    java.time.LocalDate defaultEntryDate(CompanyId companyId) {
        java.time.LocalDate today = java.time.LocalDate.now(java.time.ZoneId.of("America/Santiago"));
        if (companyRepository == null) {
            return today;
        }
        return companyRepository.findById(companyId)
                .map(com.casrusil.siierpai.modules.sso.domain.model.Company::getActivityStartDate)
                .filter(d -> d.getYear() >= today.getYear() && !d.isAfter(today))
                .orElse(today);
    }

    @Transactional
    public void setOpeningBalance(CompanyId companyId, List<OpeningBalanceItem> items) {
        setOpeningBalance(companyId, items, null);
    }

    /**
     * Registra el asiento de apertura una sola vez por empresa.
     *
     * @param entryDate fecha del asiento; si es null se usa {@link #defaultEntryDate(CompanyId)}
     */
    @Transactional
    public void setOpeningBalance(CompanyId companyId, List<OpeningBalanceItem> items, java.time.LocalDate entryDate) {
        // Subir el balance dos veces duplicaba todos los saldos.
        if (accountingEntryRepository.existsByReference(companyId, REFERENCE_TYPE, REFERENCE_ID)) {
            throw new IllegalStateException(
                    "La empresa ya tiene un asiento de apertura. Anúlalo antes de cargar otro balance.");
        }
        // 1. Crear cuentas faltantes
        for (OpeningBalanceItem item : items) {
            ensureAccountExists(companyId, item);
        }

        // 2. Construir Asiento con Builder (Fusión y Signos Correctos)
        com.casrusil.siierpai.modules.accounting.domain.service.AccountingEntryBuilder builder = new com.casrusil.siierpai.modules.accounting.domain.service.AccountingEntryBuilder();

        for (OpeningBalanceItem item : items) {
            String code = item.accountCode();
            BigDecimal debitIn = item.debit() == null ? BigDecimal.ZERO : item.debit();
            BigDecimal creditIn = item.credit() == null ? BigDecimal.ZERO : item.credit();
            // El lado lo da el saldo neto, no la clase de la cuenta. Antes las cuentas 1, 5
            // y 6 iban siempre al debe y el resto al haber: una cuenta reguladora (por
            // ejemplo, depreciación acumulada, saldo acreedor en clase 1) quedaba invertida.
            BigDecimal net = debitIn.subtract(creditIn);
            if (net.signum() == 0) {
                continue;
            }
            BigDecimal debit = net.signum() > 0 ? net : BigDecimal.ZERO;
            BigDecimal credit = net.signum() < 0 ? net.negate() : BigDecimal.ZERO;

            String name = (item.accountName() != null) ? item.accountName() : "Saldo Inicial";
            builder.addLine(code, name, debit, credit);
        }

        if (builder.isBalanced()) {
            AccountingEntry entry = new AccountingEntry(
                    companyId, entryDate != null ? entryDate : defaultEntryDate(companyId), "Asiento de Apertura",
                    REFERENCE_ID, REFERENCE_TYPE, null, null, null, null, "POSTED", builder.build(), EntryType.OPENING);
            accountingEntryService.recordEntry(entry);
        } else {
            throw new IllegalArgumentException("El asiento de apertura no cuadra: el total del debe y del haber debe ser igual.");
        }
    }

    private void ensureAccountExists(CompanyId companyId, OpeningBalanceItem item) {
        if (accountRepository.findByCode(companyId, item.accountCode()).isEmpty()) {
            AccountType type = inferTypeFromCode(item.accountCode());
            String name = (item.accountName() != null && !item.accountName().isBlank())
                    ? item.accountName()
                    : "Cuenta Importada " + item.accountCode();

            Account newAccount = new Account(
                    companyId,
                    item.accountCode(),
                    name,
                    type,
                    "Auto-generada por Carga de Balance");
            accountRepository.save(newAccount);
        }
    }

    private AccountType inferTypeFromCode(String code) {
        if (code == null || code.isEmpty())
            return AccountType.ASSET;
        char firstDigit = code.charAt(0);
        return switch (firstDigit) {
            case '1' -> AccountType.ASSET;
            case '2' -> AccountType.LIABILITY;
            case '3' -> AccountType.EQUITY;
            case '4' -> AccountType.REVENUE;
            case '5' -> AccountType.EXPENSE;
            case '6' -> AccountType.EXPENSE;
            default -> AccountType.ASSET;
        };
    }

    public record OpeningBalanceItem(String accountCode, String accountName, BigDecimal debit, BigDecimal credit) {
    }
}
