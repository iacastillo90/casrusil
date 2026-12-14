package com.casrusil.siierpai.modules.accounting.infrastructure.web;

import com.casrusil.siierpai.modules.accounting.application.service.DuplicateInvoiceDetector;
import com.casrusil.siierpai.modules.accounting.application.service.SiiAuditorService;
import com.casrusil.siierpai.modules.accounting.application.service.SuspiciousAmountDetector;
import com.casrusil.siierpai.modules.accounting.domain.dto.SiiAuditReportDTO;
import com.casrusil.siierpai.modules.accounting.infrastructure.web.dto.TaxReconciliationDetailDto;
import com.casrusil.siierpai.modules.invoicing.application.service.InvoiceProcessingErrorService;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** F07: /audit/reconciliation usa el mes en curso de Chile por omisión y los datos reales. */
class AuditControllerReconciliationTest {

    private final SiiAuditorService auditor = mock(SiiAuditorService.class);

    private AuditController controllerAt(String instant) {
        return new AuditController(mock(DuplicateInvoiceDetector.class), mock(SuspiciousAmountDetector.class),
                mock(InvoiceProcessingErrorService.class), auditor,
                Clock.fixed(Instant.parse(instant), ZoneOffset.UTC));
    }

    @Test
    void sinPeriodo_usaElMesEnCursoDeChile_noUnoFijo() {
        // 1 de diciembre 02:00 UTC = 30 de noviembre 23:00 en Chile (UTC-3).
        assertEquals(YearMonth.of(2026, 11), controllerAt("2026-12-01T02:00:00Z").resolvePeriod(null));
        assertEquals(YearMonth.of(2026, 12), controllerAt("2026-12-14T15:00:00Z").resolvePeriod(" "));
        assertEquals(YearMonth.of(2025, 10), controllerAt("2026-12-14T15:00:00Z").resolvePeriod("2025-10"));
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> controllerAt("2026-12-14T15:00:00Z").resolvePeriod("10/2025"));
        assertTrue(e.getMessage().contains("AAAA-MM"));
    }

    @Test
    void devuelveLasDiferenciasRealesDeLaEmpresaDeLaSesion() {
        CompanyId company = new CompanyId(UUID.randomUUID());
        when(auditor.compareWithSii(company, 12, 2026)).thenReturn(new SiiAuditReportDTO(
                new SiiAuditReportDTO.TaxSummary(BigDecimal.ZERO, BigDecimal.ZERO, 1),
                new SiiAuditReportDTO.TaxSummary(BigDecimal.ZERO, BigDecimal.ZERO, 1),
                List.of(new SiiAuditReportDTO.DiscrepancyItem("33", 482L, "76244055-5", LocalDate.of(2026, 12, 3),
                        new BigDecimal("119000"), new BigDecimal("100000"), "AMOUNT_MISMATCH", "CRITICAL")),
                false));

        AtomicReference<List<TaxReconciliationDetailDto>> body = new AtomicReference<>();
        CompanyContext.runInCompanyContext(company,
                () -> body.set(controllerAt("2026-12-14T15:00:00Z").getTaxReconciliation(null).getBody()));

        verify(auditor).compareWithSii(company, 12, 2026);
        assertEquals(1, body.get().size());
        TaxReconciliationDetailDto row = body.get().get(0);
        assertEquals("2026-12", row.period());
        assertEquals("Factura Electrónica", row.documentType());
        assertEquals(482L, row.folio());
        assertEquals("AMOUNT_MISMATCH", row.status());
        assertEquals(0, new BigDecimal("19000").compareTo(row.difference()));
    }
}
