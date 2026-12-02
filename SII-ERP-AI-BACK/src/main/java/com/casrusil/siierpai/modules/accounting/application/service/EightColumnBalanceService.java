package com.casrusil.siierpai.modules.accounting.application.service;

import com.casrusil.siierpai.modules.accounting.domain.model.Account;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.model.EntryType;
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
import java.util.stream.Collectors;

/**
 * Balance tributario de 8 columnas: sumas (debe/haber), saldos
 * (deudor/acreedor), inventario (activo/pasivo) y resultados
 * (pérdidas/ganancias).
 *
 * <p>Clasificación por el primer dígito del plan de cuentas: 1, 2 y 3 van a
 * inventario (activo, pasivo y patrimonio); 4 en adelante a resultados. El
 * resultado del ejercicio (ganancias − pérdidas) se agrega a la columna que
 * corresponda para que inventario y resultados cuadren. Se excluyen los
 * asientos de cierre (CLOSING): el balance se presenta antes del cierre.</p>
 */
@Service
public class EightColumnBalanceService {

    private final AccountingEntryRepository entryRepository;
    private final AccountRepository accountRepository;

    public EightColumnBalanceService(AccountingEntryRepository entryRepository, AccountRepository accountRepository) {
        this.entryRepository = entryRepository;
        this.accountRepository = accountRepository;
    }

    public record Row(String accountCode, String accountName,
            BigDecimal debits, BigDecimal credits,
            BigDecimal debitBalance, BigDecimal creditBalance,
            BigDecimal assets, BigDecimal liabilities,
            BigDecimal losses, BigDecimal gains) {
    }

    public record Totals(BigDecimal debits, BigDecimal credits,
            BigDecimal debitBalance, BigDecimal creditBalance,
            BigDecimal assets, BigDecimal liabilities,
            BigDecimal losses, BigDecimal gains) {
    }

    /**
     * @param result      ganancias − pérdidas (positivo = utilidad)
     * @param finalTotals totales tras agregar el resultado; deben cuadrar de a pares
     */
    public record EightColumnBalance(LocalDate from, LocalDate to, List<Row> rows, Totals totals,
            BigDecimal result, Totals finalTotals, boolean balanced) {
    }

    public EightColumnBalance generate(CompanyId companyId, LocalDate from, LocalDate to) {
        if (from == null || to == null || to.isBefore(from)) {
            throw new IllegalArgumentException("Rango de fechas inválido");
        }
        Map<String, BigDecimal[]> sums = new TreeMap<>();
        for (AccountingEntry entry : entryRepository.findByCompanyIdAndEntryDateBetween(companyId, from, to)) {
            if (entry.getType() == EntryType.CLOSING) {
                continue;
            }
            if (entry.getEntryDate().isBefore(from) || entry.getEntryDate().isAfter(to)) {
                continue;
            }
            for (AccountingEntryLine line : entry.getLines()) {
                BigDecimal[] acc = sums.computeIfAbsent(line.accountCode(),
                        k -> new BigDecimal[] { BigDecimal.ZERO, BigDecimal.ZERO });
                acc[0] = acc[0].add(nz(line.debit()));
                acc[1] = acc[1].add(nz(line.credit()));
            }
        }
        Map<String, String> names = accountRepository.findAll(companyId).stream()
                .collect(Collectors.toMap(Account::getCode, Account::getName, (a, b) -> a));

        List<Row> rows = new ArrayList<>();
        BigDecimal[] t = zeros(8);
        for (Map.Entry<String, BigDecimal[]> e : sums.entrySet()) {
            String code = e.getKey();
            BigDecimal debits = e.getValue()[0];
            BigDecimal credits = e.getValue()[1];
            BigDecimal diff = debits.subtract(credits);
            BigDecimal debitBalance = diff.signum() > 0 ? diff : BigDecimal.ZERO;
            BigDecimal creditBalance = diff.signum() < 0 ? diff.negate() : BigDecimal.ZERO;
            boolean balanceSheet = isBalanceSheet(code);
            Row row = new Row(code, names.getOrDefault(code, "Cuenta " + code), debits, credits,
                    debitBalance, creditBalance,
                    balanceSheet ? debitBalance : BigDecimal.ZERO,
                    balanceSheet ? creditBalance : BigDecimal.ZERO,
                    balanceSheet ? BigDecimal.ZERO : debitBalance,
                    balanceSheet ? BigDecimal.ZERO : creditBalance);
            rows.add(row);
            BigDecimal[] vals = { row.debits(), row.credits(), row.debitBalance(), row.creditBalance(), row.assets(),
                    row.liabilities(), row.losses(), row.gains() };
            for (int i = 0; i < 8; i++) {
                t[i] = t[i].add(vals[i]);
            }
        }
        Totals totals = new Totals(t[0], t[1], t[2], t[3], t[4], t[5], t[6], t[7]);
        BigDecimal result = totals.gains().subtract(totals.losses());

        // Utilidad: va al pasivo (patrimonio) y a la columna de pérdidas; pérdida: al
        // activo y a la columna de ganancias.
        BigDecimal profit = result.max(BigDecimal.ZERO);
        BigDecimal loss = result.min(BigDecimal.ZERO).negate();
        Totals finalTotals = new Totals(t[0], t[1], t[2], t[3],
                t[4].add(loss), t[5].add(profit), t[6].add(profit), t[7].add(loss));
        boolean balanced = eq(finalTotals.debits(), finalTotals.credits())
                && eq(finalTotals.debitBalance(), finalTotals.creditBalance())
                && eq(finalTotals.assets(), finalTotals.liabilities())
                && eq(finalTotals.losses(), finalTotals.gains());
        return new EightColumnBalance(from, to, rows, totals, result, finalTotals, balanced);
    }

    private static boolean isBalanceSheet(String code) {
        char c = code.isEmpty() ? '9' : code.charAt(0);
        return c == '1' || c == '2' || c == '3';
    }

    private static boolean eq(BigDecimal a, BigDecimal b) {
        return a.compareTo(b) == 0;
    }

    private static BigDecimal[] zeros(int n) {
        BigDecimal[] arr = new BigDecimal[n];
        java.util.Arrays.fill(arr, BigDecimal.ZERO);
        return arr;
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

}
