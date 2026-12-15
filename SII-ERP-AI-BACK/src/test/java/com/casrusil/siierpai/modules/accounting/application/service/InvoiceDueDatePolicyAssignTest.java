package com.casrusil.siierpai.modules.accounting.application.service;

import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.model.PaymentStatus;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** B33: vencimiento que se guarda con cada factura nueva. */
class InvoiceDueDatePolicyAssignTest {

    private static final LocalDate ISSUED = LocalDate.of(2026, 12, 8);
    private final CompanyId company = new CompanyId(UUID.randomUUID());

    @Test
    void sinVencimiento_emisionMasPlazoLegal() {
        Invoice invoice = InvoiceDueDatePolicy.legal().assign(invoice(null));
        assertThat(invoice.getDueDate()).isEqualTo(LocalDate.of(2027, 1, 7));
        assertThat(invoice.getDueDateSource()).isEqualTo(InvoiceDueDatePolicy.SOURCE_PAYMENT_TERM);
    }

    @Test
    void sinVencimiento_conPlazoConfigurado() {
        Invoice invoice = new InvoiceDueDatePolicy(45).assign(invoice(null));
        assertThat(invoice.getDueDate()).isEqualTo(ISSUED.plusDays(45));
        assertThat(invoice.getDueDateSource()).isEqualTo("PLAZO_CONFIGURADO_45_DIAS");
    }

    @Test
    void conVencimientoDelDocumento_seRespeta_inclusoAlContado() {
        Invoice later = InvoiceDueDatePolicy.legal().assign(invoice(ISSUED.plusDays(10)));
        assertThat(later.getDueDate()).isEqualTo(ISSUED.plusDays(10));
        assertThat(later.getDueDateSource()).isEqualTo(InvoiceDueDatePolicy.SOURCE_DOCUMENT);

        Invoice sameDay = InvoiceDueDatePolicy.legal().assign(invoice(ISSUED));
        assertThat(sameDay.getDueDate()).isEqualTo(ISSUED);
        assertThat(sameDay.getDueDateSource()).isEqualTo(InvoiceDueDatePolicy.SOURCE_DOCUMENT);
    }

    @Test
    void vencimientoAnteriorALaEmision_seRecalcula() {
        Invoice invoice = InvoiceDueDatePolicy.legal().assign(invoice(ISSUED.minusDays(1)));
        assertThat(invoice.getDueDate()).isEqualTo(ISSUED.plusDays(30));
    }

    @Test
    void yaAsignado_noCambia_yResolveLoUsa() {
        Invoice assigned = new InvoiceDueDatePolicy(45).assign(invoice(null));
        Invoice again = InvoiceDueDatePolicy.legal().assign(assigned);
        assertThat(again).isSameAs(assigned);
        InvoiceDueDatePolicy.DueDate due = InvoiceDueDatePolicy.legal().resolve(assigned, null);
        assertThat(due.date()).isEqualTo(ISSUED.plusDays(45));
        assertThat(due.source()).isEqualTo("PLAZO_CONFIGURADO_45_DIAS");
    }

    @Test
    void facturaNueva_yaNoCopiaLaEmisionComoVencimiento() {
        Invoice created = Invoice.create(company, InvoiceType.FACTURA_ELECTRONICA, 1L, "76111111-1", "78333333-3",
                ISSUED, BigDecimal.TEN, BigDecimal.ONE, BigDecimal.valueOf(11), List.of());
        assertThat(created.getDueDate()).isNull();
    }

    @Test
    void boletaSinVencimiento_contadoElDiaDeEmision() {
        for (InvoiceType type : List.of(InvoiceType.BOLETA_ELECTRONICA, InvoiceType.BOLETA_EXENTA_ELECTRONICA)) {
            Invoice boleta = new InvoiceDueDatePolicy(45).assign(invoice(type, null));
            assertThat(boleta.getDueDate()).isEqualTo(ISSUED);
            assertThat(boleta.getDueDateSource()).isEqualTo(InvoiceDueDatePolicy.SOURCE_CASH);
        }
        Invoice sameDay = InvoiceDueDatePolicy.legal().assign(invoice(InvoiceType.BOLETA_ELECTRONICA, ISSUED));
        assertThat(sameDay.getDueDateSource()).isEqualTo(InvoiceDueDatePolicy.SOURCE_CASH);
    }

    @Test
    void boletaConVencimientoPosterior_seRespetaElDocumento() {
        Invoice boleta = InvoiceDueDatePolicy.legal()
                .assign(invoice(InvoiceType.BOLETA_ELECTRONICA, ISSUED.plusDays(5)));
        assertThat(boleta.getDueDate()).isEqualTo(ISSUED.plusDays(5));
        assertThat(boleta.getDueDateSource()).isEqualTo(InvoiceDueDatePolicy.SOURCE_DOCUMENT);
    }

    @Test
    void boletaSinAsignar_resolveLaDaAlContado() {
        InvoiceDueDatePolicy.DueDate due = InvoiceDueDatePolicy.legal()
                .resolve(invoice(InvoiceType.BOLETA_ELECTRONICA, null), null);
        assertThat(due.date()).isEqualTo(ISSUED);
        assertThat(due.source()).isEqualTo(InvoiceDueDatePolicy.SOURCE_CASH);
    }

    private Invoice invoice(LocalDate due) {
        return invoice(InvoiceType.FACTURA_ELECTRONICA, due);
    }

    private Invoice invoice(InvoiceType type, LocalDate due) {
        return new Invoice(UUID.randomUUID(), company, type, 101L, "76111111-1",
                "78333333-3", "Cliente", ISSUED, due, new BigDecimal("100000"), new BigDecimal("19000"),
                new BigDecimal("119000"), BigDecimal.ZERO, BigDecimal.ZERO, Invoice.ORIGIN_SII, TransactionType.SALE,
                PaymentStatus.PENDING, List.of(), "CLP");
    }
}
