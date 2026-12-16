package com.casrusil.siierpai.modules.accounting.domain.service;

import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.model.ClosedPeriod;
import com.casrusil.siierpai.modules.accounting.domain.model.EntryType;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.accounting.domain.port.out.ClosedPeriodRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.domain.valueobject.UserId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.Collections;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PeriodClosingServiceTest {

    @Mock
    private ClosedPeriodRepository closedPeriodRepository;

    @Mock
    private AccountingEntryRepository accountingEntryRepository;

    @Mock
    private AccountingEntryService accountingEntryService;

    private PeriodClosingService periodClosingService;

    @BeforeEach
    void setUp() {
        periodClosingService = new PeriodClosingService(
                closedPeriodRepository,
                accountingEntryRepository,
                accountingEntryService);
    }

    @Test
    void shouldClosePeriod() {
        CompanyId companyId = new CompanyId(UUID.randomUUID());
        UserId userId = new UserId(UUID.randomUUID());
        YearMonth period = YearMonth.of(2023, 10);

        when(closedPeriodRepository.exists(companyId, period)).thenReturn(false);
        when(accountingEntryRepository.findByCompanyIdAndEntryDateBetween(companyId, period.atDay(1),
                period.atEndOfMonth())).thenReturn(Collections.emptyList());
        when(closedPeriodRepository.save(any(ClosedPeriod.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ClosedPeriod result = periodClosingService.closePeriod(companyId, period, userId);

        assertNotNull(result);
        assertEquals(period, result.getPeriod());
        verify(closedPeriodRepository).save(any(ClosedPeriod.class));
        verifyNoInteractions(accountingEntryService);
    }

    @Test
    void cierreSaldaCadaCuentaDeResultadoConSuSaldoNetoYConFechaDeFinDeMes() {
        CompanyId companyId = new CompanyId(UUID.randomUUID());
        UserId userId = new UserId(UUID.randomUUID());
        YearMonth period = YearMonth.of(2025, 2);

        // Venta 1.000 neta, nota de crédito por 200 (debe en ventas) y un gasto de 300.
        var venta = entry(companyId, period.atDay(5),
                AccountingEntryLine.debit("110501", "Clientes", new BigDecimal("1000")),
                AccountingEntryLine.credit("410101", "Ventas", new BigDecimal("1000")));
        var notaCredito = entry(companyId, period.atDay(9),
                AccountingEntryLine.debit("410101", "Ventas", new BigDecimal("200")),
                AccountingEntryLine.credit("110501", "Clientes", new BigDecimal("200")));
        var gasto = entry(companyId, period.atDay(12),
                AccountingEntryLine.debit("520901", "Gastos", new BigDecimal("300")),
                AccountingEntryLine.credit("110101", "Caja", new BigDecimal("300")));

        when(closedPeriodRepository.exists(companyId, period)).thenReturn(false);
        when(accountingEntryRepository.findByCompanyIdAndEntryDateBetween(companyId, period.atDay(1),
                period.atEndOfMonth())).thenReturn(java.util.List.of(venta, notaCredito, gasto));
        when(closedPeriodRepository.save(any(ClosedPeriod.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ClosedPeriod result = periodClosingService.closePeriod(companyId, period, userId);

        var captor = org.mockito.ArgumentCaptor.forClass(AccountingEntry.class);
        verify(accountingEntryService).recordEntry(captor.capture());
        AccountingEntry cierre = captor.getValue();
        assertEquals(period.atEndOfMonth(), cierre.getEntryDate(), "el cierre va con fecha del último día del mes");
        assertEquals(EntryType.CLOSING, cierre.getType());
        assertLine(cierre, "410101", "800", "0"); // se salda el neto de ventas, no el bruto
        assertLine(cierre, "520901", "0", "300");
        assertLine(cierre, "3302", "0", "500"); // utilidad del ejercicio
        assertEquals(0, new BigDecimal("500").compareTo(result.getProfitLoss()));
    }

    private static AccountingEntry entry(CompanyId companyId, java.time.LocalDate date, AccountingEntryLine... lines) {
        return new AccountingEntry(companyId, date, "test", null, "MANUAL", null, null, null, null, "POSTED",
                java.util.List.of(lines), EntryType.NORMAL);
    }

    private static void assertLine(AccountingEntry entry, String code, String debit, String credit) {
        AccountingEntryLine line = entry.getLines().stream().filter(l -> l.accountCode().equals(code)).findFirst()
                .orElseThrow(() -> new AssertionError("falta la cuenta " + code + " en " + entry.getLines()));
        assertEquals(0, new BigDecimal(debit).compareTo(line.debit()), code + " debe");
        assertEquals(0, new BigDecimal(credit).compareTo(line.credit()), code + " haber");
    }

    @Test
    void shouldValidateOpenPeriod() {
        CompanyId companyId = new CompanyId(UUID.randomUUID());
        YearMonth period = YearMonth.of(2023, 10);

        when(closedPeriodRepository.exists(companyId, period)).thenReturn(false);

        assertDoesNotThrow(() -> periodClosingService.validatePeriodOpen(companyId, period));
    }

    @Test
    void shouldThrowExceptionWhenPeriodIsClosed() {
        CompanyId companyId = new CompanyId(UUID.randomUUID());
        YearMonth period = YearMonth.of(2023, 10);

        when(closedPeriodRepository.exists(companyId, period)).thenReturn(true);

        assertThrows(IllegalStateException.class, () -> periodClosingService.validatePeriodOpen(companyId, period));
    }
}
