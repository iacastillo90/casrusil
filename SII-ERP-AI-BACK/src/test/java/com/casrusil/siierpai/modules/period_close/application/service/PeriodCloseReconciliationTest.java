package com.casrusil.siierpai.modules.period_close.application.service;

import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountRepository;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.bankingsync.domain.model.BankTransaction;
import com.casrusil.siierpai.modules.bankingsync.domain.port.out.BankTransactionRepository;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Pendiente de B3: el cierre cuenta los movimientos bancarios sin conciliar del período. */
class PeriodCloseReconciliationTest {

    private final CompanyId company = CompanyId.random();
    private final YearMonth period = YearMonth.of(2026, 12);
    private final BankTransactionRepository bank = mock(BankTransactionRepository.class);
    private final AccountingEntryRepository entries = mock(AccountingEntryRepository.class);
    private final InvoiceRepository invoices = mock(InvoiceRepository.class);
    private final PeriodCloseAuditorService service = new PeriodCloseAuditorService(null, null, entries,
            mock(AccountRepository.class), invoices,
            mock(com.casrusil.siierpai.modules.accounting.domain.service.PeriodClosingService.class), bank);

    @Test
    void cuentaLosMovimientosSinConciliarDelPeriodo() {
        BankTransaction conciliado = tx("2026-12-03T10:00", 50_000);
        conciliado.markAsReconciled();
        BankTransaction ignorado = tx("2026-12-04T10:00", 9_000);
        ignorado.markAsIgnored();
        stub(List.of(conciliado, ignorado,
                tx("2026-12-05T10:00", -45_990), tx("2026-12-06T10:00", 120_000),
                tx("2026-11-30T10:00", 1_000))); // fuera del período

        var findings = service.inspect(company, period);

        assertThat(findings.warnings()).anyMatch(w -> w.equals(
                "Conciliación bancaria: 2 de 3 movimientos del período sin conciliar (por $165.990)."));
        assertThat(findings.blocking()).noneMatch(b -> b.contains("Conciliación"));
    }

    @Test
    void sinMovimientos_diceQueNoSePudoVerificar() {
        stub(List.of());
        assertThat(service.inspect(company, period).warnings())
                .anyMatch(w -> w.contains("no hay movimientos bancarios importados ni sincronizados"));
    }

    @Test
    void todoConciliado() {
        BankTransaction t = tx("2026-12-03T10:00", 50_000);
        t.markAsReconciled();
        stub(List.of(t));
        assertThat(service.inspect(company, period).warnings())
                .contains("Conciliación bancaria: los 1 movimientos del período están conciliados.");
    }

    private void stub(List<BankTransaction> txs) {
        when(bank.findByCompanyId(company)).thenReturn(txs);
        when(entries.findByCompanyIdAndEntryDateBetween(any(), any(), any())).thenReturn(List.of());
        when(entries.findByCompanyId(any())).thenReturn(List.of());
        when(invoices.findByCompanyIdAndDateBetween(any(), any(), any())).thenReturn(List.of());
        when(invoices.findByCompanyId(any())).thenReturn(List.of());
    }

    private BankTransaction tx(String when, long amount) {
        return BankTransaction.create(company, "Banco", "123", "T" + when, LocalDateTime.parse(when), "mov",
                BigDecimal.valueOf(amount), "STATEMENT");
    }
}
