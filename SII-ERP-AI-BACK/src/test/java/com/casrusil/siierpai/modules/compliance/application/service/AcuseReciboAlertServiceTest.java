package com.casrusil.siierpai.modules.compliance.application.service;

import com.casrusil.siierpai.modules.accounting.domain.model.AnomalyWarning;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.model.PaymentStatus;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** B27: las alertas de acuse de recibo salen de las facturas recibidas de la empresa, no de un texto fijo. */
class AcuseReciboAlertServiceTest {

    private final InvoiceRepository invoices = mock(InvoiceRepository.class);
    private final CompanyId company = CompanyId.random();
    private final CompanyId otherCompany = CompanyId.random();

    private AcuseReciboAlertService serviceAt(String today) {
        Clock clock = Clock.fixed(LocalDate.parse(today).atStartOfDay(ZoneId.systemDefault()).toInstant(),
                ZoneId.systemDefault());
        return new AcuseReciboAlertService(invoices, clock);
    }

    @Test
    void empresaSinFacturasRecibidasNoTieneAlertas() {
        when(invoices.findByCompanyId(company)).thenReturn(List.of(
                invoice(company, 101, "2026-12-01", TransactionType.SALE, InvoiceType.FACTURA_ELECTRONICA,
                        PaymentStatus.PENDING)));

        assertThat(serviceAt("2026-12-08").getPendingAlerts(company)).isEmpty();
        // Ningún texto inventado ("Folio #7743", "Computación Spa") para una empresa sin datos.
        when(invoices.findByCompanyId(otherCompany)).thenReturn(List.of());
        assertThat(serviceAt("2026-12-08").getPendingAlerts(otherCompany)).isEmpty();
    }

    @Test
    void alertaConLosDatosDeLaFacturaYSeveridadSegunDiasRestantes() {
        when(invoices.findByCompanyId(company)).thenReturn(List.of(
                // emitida el 01-12: plazo vence el 09-12 → mañana → crítica
                invoice(company, 5001, "2026-12-01", TransactionType.PURCHASE, InvoiceType.FACTURA_ELECTRONICA,
                        PaymentStatus.PENDING),
                // emitida el 03-12: vence el 11-12 → en 3 días → advertencia
                invoice(company, 5002, "2026-12-03", TransactionType.PURCHASE, InvoiceType.FACTURA_ELECTRONICA,
                        PaymentStatus.PENDING),
                // emitida el 05-12: vence el 13-12 → faltan 5 días, todavía no se avisa
                invoice(company, 5003, "2026-12-05", TransactionType.PURCHASE, InvoiceType.FACTURA_ELECTRONICA,
                        PaymentStatus.PENDING),
                // plazo vencido (20-11 + 8 = 28-11): ya quedó aceptada, no se avisa
                invoice(company, 4999, "2026-11-20", TransactionType.PURCHASE, InvoiceType.FACTURA_ELECTRONICA,
                        PaymentStatus.PENDING),
                // pagada: aceptada en los hechos
                invoice(company, 5004, "2026-12-02", TransactionType.PURCHASE, InvoiceType.FACTURA_ELECTRONICA,
                        PaymentStatus.PAID),
                // nota de crédito: no admite reclamo de contenido
                invoice(company, 70, "2026-12-02", TransactionType.PURCHASE,
                        InvoiceType.NOTA_CREDITO_ELECTRONICA, PaymentStatus.PENDING)));

        List<AnomalyWarning> alerts = serviceAt("2026-12-08").getPendingAlerts(company);

        assertThat(alerts).hasSize(2);
        assertThat(alerts.get(0).severity()).isEqualTo(AnomalyWarning.Severity.CRITICAL);
        assertThat(alerts.get(0).message())
                .contains("folio 5001", "Proveedor Sur SA", "79444444-7", "mañana", "09-12-2026");
        assertThat(alerts.get(1).severity()).isEqualTo(AnomalyWarning.Severity.WARNING);
        assertThat(alerts.get(1).message()).contains("folio 5002", "en 3 días", "11-12-2026");
        assertThat(alerts).noneMatch(a -> a.message().contains("7743") || a.message().contains("Computación"));
    }

    private Invoice invoice(CompanyId companyId, long folio, String date, TransactionType tx, InvoiceType type,
            PaymentStatus status) {
        LocalDate d = LocalDate.parse(date);
        boolean purchase = tx == TransactionType.PURCHASE;
        return new Invoice(UUID.randomUUID(), companyId, type, folio,
                purchase ? "79444444-7" : "76111111-6", purchase ? "76111111-6" : "78333333-3",
                purchase ? "Proveedor Sur SA" : "Cliente Uno Ltda", d, null, new BigDecimal("1000000"),
                new BigDecimal("190000"), new BigDecimal("1190000"), BigDecimal.ZERO, BigDecimal.ZERO,
                Invoice.ORIGIN_MANUAL, tx, status, Collections.emptyList(), "CLP");
    }
}
