package com.casrusil.siierpai.modules.period_close.application.service;

import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.accounting.domain.service.PeriodClosingService;
import com.casrusil.siierpai.modules.bankingsync.domain.model.BankTransaction;
import com.casrusil.siierpai.modules.bankingsync.domain.port.out.BankTransactionRepository;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository;
import com.casrusil.siierpai.modules.period_close.domain.dto.PeriodAuditResponse;
import com.casrusil.siierpai.modules.period_close.domain.dto.PeriodCloseRequest;
import com.casrusil.siierpai.modules.period_close.domain.model.PeriodAuditLog;
import com.casrusil.siierpai.modules.period_close.domain.port.PeriodAuditLogRepositoryPort;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.domain.valueobject.UserId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PeriodCloseAuditorServiceTest {

    private final PeriodAuditLogRepositoryPort auditLogRepository = mock(PeriodAuditLogRepositoryPort.class);
    private final AiIntegrationService aiIntegrationService = mock(AiIntegrationService.class);
    private final AccountingEntryRepository entries = mock(AccountingEntryRepository.class);
    private final InvoiceRepository invoices = mock(InvoiceRepository.class);
    private final BankTransactionRepository bank = mock(BankTransactionRepository.class);
    private final PeriodClosingService closing = mock(PeriodClosingService.class);
    private final PeriodCloseAuditorService service = new PeriodCloseAuditorService(
            auditLogRepository, aiIntegrationService, entries, invoices, bank, closing);

    private final UUID companyUuid = UUID.randomUUID();
    private final CompanyId company = new CompanyId(companyUuid);
    private final YearMonth period = YearMonth.of(2026, 11);
    private final PeriodCloseRequest request = PeriodCloseRequest.builder().year(2026).month(11).build();

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private void stubEmptyPeriod() {
        when(entries.findByCompanyIdAndEntryDateBetween(eq(company), any(), any())).thenReturn(List.of());
        when(invoices.findByCompanyIdAndDateBetween(eq(company), any(), any())).thenReturn(List.of());
        when(bank.findByCompanyId(company)).thenReturn(List.of());
        when(aiIntegrationService.analyzeMismatches(anyList(), anyString())).thenReturn("ok");
        when(auditLogRepository.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    @Test
    void unPeriodoSinObservacionesQuedaListoParaCerrar() {
        stubEmptyPeriod();

        PeriodAuditResponse response = service.auditPeriod(request, companyUuid.toString());

        assertEquals("2026-11", response.getPeriod());
        assertTrue(response.getIssuesFound().isEmpty());
        assertTrue(response.isReadyToClose());
    }

    @Test
    void detectaFacturaSinAsientoYMovimientoBancarioSinConciliar() {
        stubEmptyPeriod();
        Invoice invoice = mock(Invoice.class);
        when(invoice.getId()).thenReturn(UUID.randomUUID());
        when(invoice.getType()).thenReturn(InvoiceType.FACTURA_ELECTRONICA);
        when(invoice.getFolio()).thenReturn(99L);
        when(invoice.getDate()).thenReturn(LocalDate.of(2026, 11, 5));
        when(invoices.findByCompanyIdAndDateBetween(eq(company), any(), any())).thenReturn(List.of(invoice));
        when(entries.existsByReference(eq(company), eq("INVOICE"), anyString())).thenReturn(false);
        when(bank.findByCompanyId(company)).thenReturn(List.of(BankTransaction.create(company, "Banco", "1", "m1",
                LocalDateTime.of(2026, 11, 10, 9, 0), "Abono", new BigDecimal("1000"))));

        PeriodAuditResponse response = service.auditPeriod(request, companyUuid.toString());

        assertFalse(response.isReadyToClose());
        assertEquals(2, response.getIssuesFound().size());
        assertTrue(response.getIssuesFound().get(0).contains("folio 99"));
        assertTrue(response.getIssuesFound().get(1).contains("sin conciliar"));
    }

    @Test
    void detectaAsientoDescuadrado() {
        stubEmptyPeriod();
        AccountingEntry entry = mock(AccountingEntry.class);
        when(entry.getEntryDate()).thenReturn(LocalDate.of(2026, 11, 3));
        when(entry.getDescription()).thenReturn("Ajuste");
        when(entry.getLines()).thenReturn(List.of(
                new AccountingEntryLine("110501", "Caja", new BigDecimal("100"), BigDecimal.ZERO),
                new AccountingEntryLine("410101", "Ventas", BigDecimal.ZERO, new BigDecimal("90"))));
        when(entries.findByCompanyIdAndEntryDateBetween(eq(company), any(), any())).thenReturn(List.of(entry));

        PeriodAuditResponse response = service.auditPeriod(request, companyUuid.toString());

        assertEquals(1, response.getIssuesFound().size());
        assertTrue(response.getIssuesFound().get(0).contains("descuadrado"));
    }

    @Test
    void elCierreUsaElServicioContableConElUsuarioAutenticado() {
        UserId user = UserId.generate();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, List.of()));
        when(auditLogRepository.findByPeriodAndCompanyId(period, companyUuid.toString()))
                .thenReturn(Optional.of(PeriodAuditLog.builder().period(period).isResolved(true).build()));

        service.executeClose(request, companyUuid.toString());

        verify(closing).closePeriod(company, period, user);
    }

    @Test
    void noCierraSiLaAuditoriaTieneObservaciones() {
        when(auditLogRepository.findByPeriodAndCompanyId(period, companyUuid.toString()))
                .thenReturn(Optional.of(PeriodAuditLog.builder().period(period).isResolved(false).build()));

        assertThrows(IllegalStateException.class, () -> service.executeClose(request, companyUuid.toString()));
        verifyNoInteractions(closing);
    }
}
