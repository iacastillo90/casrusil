package com.casrusil.siierpai.modules.period_close.application.service;

import com.casrusil.siierpai.modules.accounting.domain.model.Account;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountType;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.model.EntryType;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountRepository;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.accounting.domain.service.PeriodClosingService;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository;
import com.casrusil.siierpai.modules.period_close.domain.dto.PeriodAuditResponse;
import com.casrusil.siierpai.modules.period_close.domain.dto.PeriodCloseRequest;
import com.casrusil.siierpai.modules.period_close.domain.model.PeriodAuditLog;
import com.casrusil.siierpai.modules.period_close.domain.port.PeriodAuditLogRepositoryPort;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PeriodCloseAuditorServiceTest {

    private static final CompanyId COMPANY = CompanyId.random();
    private static final YearMonth NOV = YearMonth.of(2026, 11);

    @Mock private PeriodAuditLogRepositoryPort auditLogRepository;
    @Mock private AiIntegrationService aiIntegrationService;
    @Mock private AccountingEntryRepository accountingEntryRepository;
    @Mock private AccountRepository accountRepository;
    @Mock private InvoiceRepository invoiceRepository;
    @Mock private PeriodClosingService periodClosingService;
    @InjectMocks private PeriodCloseAuditorService auditorService;

    @BeforeEach
    void defaults() {
        when(auditLogRepository.save(any(PeriodAuditLog.class))).thenAnswer(i -> i.getArguments()[0]);
        when(accountRepository.findByCode(any(), anyString())).thenAnswer(i -> Optional.of(
                new Account(COMPANY, i.getArgument(1), "x", AccountType.ASSET, "x")));
        when(invoiceRepository.findByCompanyIdAndDateBetween(any(), any(), any())).thenReturn(List.of());
        when(accountingEntryRepository.findByCompanyIdAndEntryDateBetween(any(), any(), any())).thenReturn(List.of());
    }

    @Test
    void periodoSinObservaciones_quedaListoYNoInventaHallazgos() {
        PeriodAuditResponse response = auditorService.auditPeriod(request(), COMPANY.value().toString());

        assertThat(response.isReadyToClose()).isTrue();
        assertThat(response.getIssuesFound()).isEmpty();
        assertThat(String.join(" ", response.getIssuesFound())).doesNotContain("99432").doesNotContain("50,000");
        verify(aiIntegrationService, never()).analyzeMismatches(any(), any());
    }

    @Test
    void documentoSinAsiento_bloqueaElCierre() {
        Invoice purchase = Invoice.create(COMPANY, InvoiceType.FACTURA_ELECTRONICA, 5001L, "79444444-7",
                "76111111-6", "Proveedor Sur SA", LocalDate.of(2026, 11, 5), new BigDecimal("1000"),
                new BigDecimal("190"), new BigDecimal("1190"), BigDecimal.ZERO, BigDecimal.ZERO, Invoice.ORIGIN_SII,
                TransactionType.PURCHASE, Collections.emptyList());
        when(invoiceRepository.findByCompanyIdAndDateBetween(any(), any(), any())).thenReturn(List.of(purchase));

        PeriodAuditResponse response = auditorService.auditPeriod(request(), COMPANY.value().toString());

        assertThat(response.isReadyToClose()).isFalse();
        assertThat(response.getIssuesFound()).anyMatch(i -> i.contains("compra 33-5001"));
    }

    @Test
    void cuentaInexistente_bloquea() {
        AccountingEntry entry = new AccountingEntry(null, COMPANY, LocalDate.of(2026, 11, 3), "x", null, "MANUAL",
                null, null, null, null, "POSTED",
                List.of(AccountingEntryLine.debit("999999", "?", BigDecimal.TEN),
                        AccountingEntryLine.credit("110101", "Caja", BigDecimal.TEN)),
                EntryType.NORMAL, null);
        when(accountingEntryRepository.findByCompanyIdAndEntryDateBetween(any(), any(), any()))
                .thenReturn(List.of(entry));
        when(accountRepository.findByCode(COMPANY, "999999")).thenReturn(Optional.empty());

        PeriodAuditResponse response = auditorService.auditPeriod(request(), COMPANY.value().toString());

        assertThat(response.getIssuesFound()).anyMatch(i -> i.contains("999999"));
    }

    @Test
    void cerrarSinAuditar_esConflicto() {
        when(auditLogRepository.findByPeriodAndCompanyId(NOV, COMPANY.value().toString()))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> auditorService.executeClose(request(), COMPANY.value().toString()))
                .isInstanceOf(IllegalStateException.class);
        verify(periodClosingService, never()).closePeriod(any(), any(), any());
    }

    private static PeriodCloseRequest request() {
        return PeriodCloseRequest.builder().year(2026).month(11).build();
    }
}
