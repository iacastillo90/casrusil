package com.casrusil.siierpai.modules.dashboard;

import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
import com.casrusil.siierpai.modules.invoicing.infrastructure.adapter.in.rest.DashboardMetricsDto;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * B8: "Facturas pendientes" del panel. Con el dataset de la auditoría v4 decía
 * "8 por $15.029.700" (5 ventas + 3 compras); deben ser las 5 ventas: $10.507.700.
 */
class DashboardPendingInvoicesTest {

    private final CompanyId company = CompanyId.random();

    @Test
    void facturasPendientesSoloCuentaVentas() {
        List<Invoice> invoices = List.of(
                sale(101, 1_190_000), sale(102, 2_975_000), sale(103, 416_500), sale(104, 4_998_000),
                sale(105, 928_200),
                purchase(5001, 1_428_000), purchase(5002, 714_000), purchase(5003, 2_380_000));

        DashboardMetricsDto metrics = DashboardMetricsDto.from(invoices);

        assertThat(metrics.pendingCount()).isEqualTo(5);
        assertThat(metrics.pendingTotal()).isEqualTo(10_507_700d);
    }

    private Invoice sale(long folio, long total) {
        return invoice(folio, total, TransactionType.SALE, "76111111-1", "78333333-3");
    }

    private Invoice purchase(long folio, long total) {
        return invoice(folio, total, TransactionType.PURCHASE, "79444444-7", "76111111-1");
    }

    private Invoice invoice(long folio, long total, TransactionType type, String issuer, String receiver) {
        BigDecimal net = BigDecimal.valueOf(Math.round(total / 1.19));
        BigDecimal t = BigDecimal.valueOf(total);
        return Invoice.create(company, InvoiceType.FACTURA_ELECTRONICA, folio, issuer, receiver, "Contraparte",
                LocalDate.now(), net, t.subtract(net), t, BigDecimal.ZERO, BigDecimal.ZERO, Invoice.ORIGIN_SII, type,
                Collections.emptyList());
    }
}
