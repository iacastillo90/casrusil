package com.casrusil.siierpai.modules.accounting.domain.service;

import com.casrusil.siierpai.modules.accounting.domain.model.Account;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountType;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountRepository;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Balance tributario de ocho columnas (sumas, saldos, inventario y resultados), el que se lleva en el
 * Libro de Inventarios y Balances y respalda el F22. Se arma con los asientos del rango, sin los de
 * cierre de período, que saldan las cuentas de resultado y dejarían las columnas de resultados en cero.
 */
@Service
public class TrialBalanceService {

    static final String PERIOD_CLOSING = "PERIOD_CLOSING";

    private final AccountingEntryRepository entryRepository;
    private final AccountRepository accountRepository;

    public TrialBalanceService(AccountingEntryRepository entryRepository, AccountRepository accountRepository) {
        this.entryRepository = entryRepository;
        this.accountRepository = accountRepository;
    }

    public record Row(String code, String name, BigDecimal debits, BigDecimal credits, BigDecimal debitBalance,
            BigDecimal creditBalance, BigDecimal assets, BigDecimal liabilities, BigDecimal losses,
            BigDecimal gains) {
    }

    public record Totals(BigDecimal debits, BigDecimal credits, BigDecimal debitBalance, BigDecimal creditBalance,
            BigDecimal assets, BigDecimal liabilities, BigDecimal losses, BigDecimal gains) {
    }

    /**
     * @param result   ganancias menos pérdidas; positivo es utilidad
     * @param balanced sumas y saldos cuadran, y el resultado del inventario coincide con el de resultados
     */
    public record TrialBalance(LocalDate from, LocalDate to, List<Row> rows, Totals totals, BigDecimal result,
            boolean balanced) {
    }

    public TrialBalance generate(CompanyId companyId, LocalDate from, LocalDate to) {
        if (from == null || to == null || from.isAfter(to)) {
            throw new IllegalArgumentException("Rango de fechas inválido: 'from' debe ser anterior o igual a 'to'.");
        }
        Map<String, Account> accounts = accountRepository.findAll(companyId).stream()
                .collect(Collectors.toMap(Account::getCode, Function.identity(), (a, b) -> a));

        Map<String, BigDecimal[]> sums = new TreeMap<>();
        Map<String, String> names = new TreeMap<>();
        for (AccountingEntry entry : entryRepository.findByCompanyIdAndEntryDateBetween(companyId, from, to)) {
            if (PERIOD_CLOSING.equals(entry.getReferenceType())) {
                continue;
            }
            for (AccountingEntryLine line : entry.getLines()) {
                BigDecimal[] s = sums.computeIfAbsent(line.accountCode(),
                        k -> new BigDecimal[] { BigDecimal.ZERO, BigDecimal.ZERO });
                s[0] = s[0].add(line.debit());
                s[1] = s[1].add(line.credit());
                names.putIfAbsent(line.accountCode(), line.accountName());
            }
        }

        List<Row> rows = new ArrayList<>();
        BigDecimal[] t = new BigDecimal[8];
        java.util.Arrays.fill(t, BigDecimal.ZERO);
        for (Map.Entry<String, BigDecimal[]> e : sums.entrySet()) {
            String code = e.getKey();
            BigDecimal debits = e.getValue()[0];
            BigDecimal credits = e.getValue()[1];
            BigDecimal net = debits.subtract(credits);
            BigDecimal debitBalance = net.max(BigDecimal.ZERO);
            BigDecimal creditBalance = net.negate().max(BigDecimal.ZERO);
            boolean balanceAccount = isBalanceAccount(accounts.get(code), code);
            BigDecimal z = BigDecimal.ZERO;
            Account account = accounts.get(code);
            String name = account != null ? account.getName() : names.getOrDefault(code, code);
            Row row = new Row(code, name, debits, credits, debitBalance, creditBalance,
                    balanceAccount ? debitBalance : z, balanceAccount ? creditBalance : z,
                    balanceAccount ? z : debitBalance, balanceAccount ? z : creditBalance);
            rows.add(row);
            BigDecimal[] values = { debits, credits, row.debitBalance(), row.creditBalance(), row.assets(),
                    row.liabilities(), row.losses(), row.gains() };
            for (int i = 0; i < 8; i++) {
                t[i] = t[i].add(values[i]);
            }
        }
        Totals totals = new Totals(t[0], t[1], t[2], t[3], t[4], t[5], t[6], t[7]);
        BigDecimal result = totals.gains().subtract(totals.losses());
        boolean balanced = totals.debits().compareTo(totals.credits()) == 0
                && totals.debitBalance().compareTo(totals.creditBalance()) == 0
                && totals.assets().subtract(totals.liabilities()).compareTo(result) == 0;
        return new TrialBalance(from, to, rows, totals, result, balanced);
    }

    /** Activo, pasivo y patrimonio van a inventario; ingresos y gastos, a resultados. */
    private static boolean isBalanceAccount(Account account, String code) {
        if (account != null && account.getType() != null) {
            AccountType type = account.getType();
            return type == AccountType.ASSET || type == AccountType.LIABILITY || type == AccountType.EQUITY;
        }
        return code.startsWith("1") || code.startsWith("2") || code.startsWith("3");
    }
}
