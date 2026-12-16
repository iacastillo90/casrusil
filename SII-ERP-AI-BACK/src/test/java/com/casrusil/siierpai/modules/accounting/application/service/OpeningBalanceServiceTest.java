package com.casrusil.siierpai.modules.accounting.application.service;

import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountRepository;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.accounting.domain.service.AccountingEntryService;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class OpeningBalanceServiceTest {

    private final AccountingEntryService entryService = mock(AccountingEntryService.class);
    private final AccountRepository accounts = mock(AccountRepository.class);
    private final AccountingEntryRepository entries = mock(AccountingEntryRepository.class);
    private final OpeningBalanceService service = new OpeningBalanceService(entryService, accounts, entries);
    private final CompanyId company = new CompanyId(UUID.randomUUID());

    private static OpeningBalanceService.OpeningBalanceItem item(String code, String debit, String credit) {
        return new OpeningBalanceService.OpeningBalanceItem(code, "Cuenta " + code, new BigDecimal(debit),
                new BigDecimal(credit));
    }

    private BigDecimal side(AccountingEntry entry, String code, boolean debit) {
        return entry.getLines().stream().filter(l -> l.accountCode().equals(code))
                .map(l -> debit ? l.debit() : l.credit()).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Test
    void respetaElSaldoAcreedorDeUnaCuentaReguladoraDelActivo() {
        when(accounts.findByCode(any(), anyString())).thenReturn(Optional.empty());
        when(entries.existsByReference(company, "OPENING", "OPENING-BAL")).thenReturn(false);

        service.setOpeningBalance(company, List.of(
                item("110501", "1000", "0"),      // caja
                item("120301", "5000", "0"),      // activo fijo
                item("120399", "0", "1500"),      // depreciación acumulada (reguladora, saldo acreedor)
                item("310101", "0", "4500")),     // capital
                LocalDate.of(2026, 1, 1));

        ArgumentCaptor<AccountingEntry> captor = ArgumentCaptor.forClass(AccountingEntry.class);
        verify(entryService).recordEntry(captor.capture());
        AccountingEntry entry = captor.getValue();
        assertEquals(LocalDate.of(2026, 1, 1), entry.getEntryDate());
        assertEquals(0, new BigDecimal("1500").compareTo(side(entry, "120399", false)));
        assertEquals(0, BigDecimal.ZERO.compareTo(side(entry, "120399", true)));
        BigDecimal debe = entry.getLines().stream().map(AccountingEntryLine::debit).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal haber = entry.getLines().stream().map(AccountingEntryLine::credit).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(0, debe.compareTo(haber));
    }

    @Test
    void noPermiteCargarUnSegundoAsientoDeApertura() {
        when(entries.existsByReference(company, "OPENING", "OPENING-BAL")).thenReturn(true);

        assertThrows(IllegalStateException.class,
                () -> service.setOpeningBalance(company, List.of(item("110501", "1", "0"), item("310101", "0", "1"))));
        verifyNoInteractions(entryService);
    }

    @Test
    void sinFechaUsaElInicioDeActividadesDeEsteAnioYSiNoLaFechaDeCarga() {
        var companies = mock(com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository.class);
        var conEmpresa = new OpeningBalanceService(entryService, accounts, entries, companies);
        LocalDate hoy = LocalDate.now(java.time.ZoneId.of("America/Santiago"));
        var empresa = com.casrusil.siierpai.modules.sso.domain.model.Company.create("76123456-0", "X", "a@x.cl");

        empresa.updateActivityStartDate(hoy.withDayOfYear(1));
        when(companies.findById(company)).thenReturn(Optional.of(empresa));
        assertEquals(hoy.withDayOfYear(1), conEmpresa.defaultEntryDate(company));

        // Un inicio de actividades de años anteriores no sirve para el balance que se carga hoy.
        empresa.updateActivityStartDate(hoy.minusYears(3));
        assertEquals(hoy, conEmpresa.defaultEntryDate(company));

        empresa.updateActivityStartDate(null);
        assertEquals(hoy, conEmpresa.defaultEntryDate(company));
    }
}
