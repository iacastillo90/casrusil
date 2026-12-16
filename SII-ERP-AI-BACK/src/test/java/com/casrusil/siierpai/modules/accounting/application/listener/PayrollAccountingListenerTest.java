package com.casrusil.siierpai.modules.accounting.application.listener;

import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountRepository;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.accounting.domain.service.AccountingEntryService;
import com.casrusil.siierpai.shared.domain.event.PayrollPeriodClosedEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PayrollAccountingListenerTest {

    private static final String COMPANY = "11111111-2222-3333-4444-555555555555";

    @Mock private AccountingEntryService accountingEntryService;
    @Mock private AccountingEntryRepository accountingEntryRepository;
    @Mock private AccountRepository accountRepository;

    private PayrollPeriodClosedEvent event() {
        return new PayrollPeriodClosedEvent(COMPANY, 10L, YearMonth.of(2026, 12),
                new BigDecimal("1219115"), new BigDecimal("60000"), new BigDecimal("137394"),
                new BigDecimal("85338"), new BigDecimal("7315"), new BigDecimal("250"),
                new BigDecimal("1048818"), new BigDecimal("83266"));
    }

    @Test
    void centralizaLaNominaAlUltimoDiaDelMesYCuadra() {
        when(accountingEntryRepository.existsByReference(any(), eq("PAYROLL"), eq("10"))).thenReturn(false);
        when(accountRepository.findByCode(any(), any())).thenReturn(Optional.empty());

        new PayrollAccountingListener(accountingEntryService, accountingEntryRepository, accountRepository)
                .handle(event());

        ArgumentCaptor<AccountingEntry> captor = ArgumentCaptor.forClass(AccountingEntry.class);
        verify(accountingEntryService).recordEntry(captor.capture());
        AccountingEntry entry = captor.getValue();
        assertThat(entry.getEntryDate()).isEqualTo(LocalDate.of(2026, 12, 31));

        Map<String, AccountingEntryLine> lines = entry.getLines().stream()
                .collect(Collectors.toMap(AccountingEntryLine::accountCode, l -> l));
        assertThat(lines.get("520101").debit()).isEqualByComparingTo("1279115");
        assertThat(lines.get("520102").debit()).isEqualByComparingTo("83266");
        assertThat(lines.get("210701").credit()).isEqualByComparingTo("1048818");
        assertThat(lines.get("210702").credit()).isEqualByComparingTo("313313");
        assertThat(lines.get("210501").credit()).isEqualByComparingTo("250");
        // Las cuentas de nómina se crean si la empresa no las tenía.
        verify(accountRepository, atLeast(4)).save(any());
    }

    @Test
    void noContabilizaDosVecesElMismoPeriodo() {
        when(accountingEntryRepository.existsByReference(any(), eq("PAYROLL"), eq("10"))).thenReturn(true);

        new PayrollAccountingListener(accountingEntryService, accountingEntryRepository, accountRepository)
                .handle(event());

        verifyNoInteractions(accountingEntryService);
    }
}
