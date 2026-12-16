package com.casrusil.siierpai.modules.accounting.domain.service;

import com.casrusil.siierpai.modules.accounting.domain.model.Account;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountType;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.model.EntryType;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountRepository;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TrialBalanceServiceTest {

    private final AccountingEntryRepository entries = mock(AccountingEntryRepository.class);
    private final AccountRepository accounts = mock(AccountRepository.class);
    private final TrialBalanceService service = new TrialBalanceService(entries, accounts);
    private final CompanyId companyId = CompanyId.random();
    private final LocalDate from = LocalDate.of(2026, 1, 1);
    private final LocalDate to = LocalDate.of(2026, 12, 31);

    private static AccountingEntryLine d(String code, String amount) {
        return new AccountingEntryLine(code, code, new BigDecimal(amount), BigDecimal.ZERO);
    }

    private static AccountingEntryLine c(String code, String amount) {
        return new AccountingEntryLine(code, code, BigDecimal.ZERO, new BigDecimal(amount));
    }

    private AccountingEntry entry(String referenceType, AccountingEntryLine... lines) {
        return new AccountingEntry(companyId, from.plusDays(10), "Asiento", "1", referenceType, null, null, null,
                null, "POSTED", List.of(lines), EntryType.NORMAL);
    }

    private static void assertAmount(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual), () -> "esperado " + expected + " y fue " + actual);
    }

    @Test
    void ochoColumnasCuadranYElResultadoDelInventarioIgualaAlDeResultados() {
        when(accounts.findAll(companyId)).thenReturn(List.of(
                new Account(companyId, "110501", "Clientes", AccountType.ASSET, ""),
                new Account(companyId, "210401", "IVA Débito", AccountType.LIABILITY, ""),
                new Account(companyId, "410101", "Ventas", AccountType.REVENUE, ""),
                new Account(companyId, "520101", "Remuneraciones", AccountType.EXPENSE, ""),
                new Account(companyId, "110201", "Banco", AccountType.ASSET, "")));
        AccountingEntry venta = entry("INVOICE", d("110501", "1190"), c("210401", "190"), c("410101", "1000"));
        AccountingEntry sueldo = entry("PAYROLL", d("520101", "400"), c("110201", "400"));
        AccountingEntry cierre = entry(TrialBalanceService.PERIOD_CLOSING, d("410101", "1000"), c("520101", "400"),
                c("330101", "600"));
        when(entries.findByCompanyIdAndEntryDateBetween(companyId, from, to)).thenReturn(List.of(venta, sueldo, cierre));

        TrialBalanceService.TrialBalance tb = service.generate(companyId, from, to);

        assertEquals(5, tb.rows().size(), "el asiento de cierre no entra");
        assertAmount("1590", tb.totals().debits());
        assertAmount("1590", tb.totals().credits());
        assertAmount("600", tb.result());
        assertAmount("1190", tb.totals().assets());
        assertAmount("590", tb.totals().liabilities());
        assertAmount("1000", tb.totals().gains());
        assertAmount("400", tb.totals().losses());
        assertTrue(tb.balanced());
    }

    @Test
    void rangoInvertidoEsUnError() {
        assertThrows(IllegalArgumentException.class, () -> service.generate(companyId, to, from));
    }
}
