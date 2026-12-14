package com.casrusil.siierpai.modules.invoicing.application.service;

import com.casrusil.siierpai.modules.crm.domain.model.Quote;
import com.casrusil.siierpai.modules.crm.domain.model.QuoteLine;
import com.casrusil.siierpai.modules.crm.domain.port.in.CrmUseCase;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceDraft;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceLine;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
import com.casrusil.siierpai.shared.domain.exception.ConflictException;
import com.casrusil.siierpai.shared.domain.exception.ErrorCodes;
import com.casrusil.siierpai.shared.domain.exception.ResourceNotFoundException;
import com.casrusil.siierpai.shared.domain.exception.UnprocessableEntityException;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import com.casrusil.siierpai.shared.test.BaseIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * D12: aceptar una cotización crea un BORRADOR de factura (no emite), con los precios netos
 * de la cotización sin reconvertir y el DTE deducido de las líneas (33 por omisión, 34 si
 * todo es exento). Postgres real (Testcontainers) con las migraciones de Flyway.
 */
class FacturaDesdeCotizacionIntegrationTest extends BaseIntegrationTest {

    @Autowired private CrmUseCase crm;
    @Autowired private InvoiceDraftService drafts;
    @Autowired private JdbcTemplate jdbc;

    private static <T> T as(CompanyId company, Callable<T> body) {
        try {
            return ScopedValue.where(CompanyContext.COMPANY_ID, company).call(body::call);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static QuoteLine line(String description, String qty, String price, boolean exempt) {
        return new QuoteLine(UUID.randomUUID(), description, new BigDecimal(qty), new BigDecimal(price), exempt);
    }

    private Quote quote(CompanyId company, List<QuoteLine> lines) {
        return as(company, () -> crm.createQuote(company, null, "76987654-3", "Cliente Prueba SpA",
                LocalDate.now().plusDays(30), lines));
    }

    private int invoicesOf(CompanyId company) {
        Integer n = jdbc.queryForObject("select count(*) from invoicing.invoices where company_id = ?",
                Integer.class, company.value());
        return n == null ? 0 : n;
    }

    @Test
    void aceptarCreaBorrador33ConNetosHeredadosYSinEmitir() {
        CompanyId company = CompanyId.random();
        Quote q = quote(company, List.of(
                line("Instalación eléctrica", "2", "150000", false),
                line("Capacitación exenta", "1", "80000", true)));

        as(company, () -> crm.acceptQuote(q.getId()));

        List<InvoiceDraft> pending = as(company, () -> drafts.list(company, InvoiceDraft.STATUS_PENDING));
        assertThat(pending).hasSize(1);
        InvoiceDraft d = pending.get(0);
        assertThat(d.getQuoteId()).isEqualTo(q.getId());
        assertThat(d.getType()).isEqualTo(InvoiceType.FACTURA_ELECTRONICA);
        assertThat(d.getReceiverRut()).isEqualTo("76987654-3");
        assertThat(d.getReceiverName()).isEqualTo("Cliente Prueba SpA");
        // Precio unitario NETO heredado sin reconvertir (no se divide por 1,19).
        assertThat(d.getLines()).extracting(l -> l.unitPrice().stripTrailingZeros())
                .containsExactly(new BigDecimal("150000").stripTrailingZeros(),
                        new BigDecimal("80000").stripTrailingZeros());
        // Neto afecto 300.000, IVA 57.000, exento 80.000, total 437.000.
        assertThat(d.getNetAmount()).isEqualByComparingTo("300000");
        assertThat(d.getTaxAmount()).isEqualByComparingTo("57000");
        assertThat(d.getExemptAmount()).isEqualByComparingTo("80000");
        assertThat(d.getTotalAmount()).isEqualByComparingTo("437000");
        // No emite: ni factura, ni folio.
        assertThat(invoicesOf(company)).isZero();
        assertThat(d.getInvoiceId()).isNull();
    }

    @Test
    void todoExentoDeduceDte34() {
        CompanyId company = CompanyId.random();
        Quote q = quote(company, List.of(line("Curso exento", "3", "50000", true)));

        as(company, () -> crm.acceptQuote(q.getId()));

        InvoiceDraft d = as(company, () -> drafts.list(company, null)).get(0);
        assertThat(d.getType()).isEqualTo(InvoiceType.FACTURA_NO_AFECTA_O_EXENTA_ELECTRONICA);
        assertThat(d.getNetAmount()).isEqualByComparingTo("0");
        assertThat(d.getTaxAmount()).isEqualByComparingTo("0");
        assertThat(d.getTotalAmount()).isEqualByComparingTo("150000");
    }

    @Test
    void aceptarDosVecesNoDuplicaElBorrador() {
        CompanyId company = CompanyId.random();
        Quote q = quote(company, List.of(line("Servicio", "1", "100000", false)));

        as(company, () -> crm.acceptQuote(q.getId()));
        as(company, () -> crm.acceptQuote(q.getId()));

        assertThat(as(company, () -> drafts.list(company, null))).hasSize(1);
    }

    @Test
    void otraEmpresaNoVeNiDescartaElBorrador() {
        CompanyId company = CompanyId.random();
        CompanyId other = CompanyId.random();
        Quote q = quote(company, List.of(line("Servicio", "1", "100000", false)));
        as(company, () -> crm.acceptQuote(q.getId()));
        UUID draftId = as(company, () -> drafts.list(company, null)).get(0).getId();

        assertThat(as(other, () -> drafts.list(other, null))).isEmpty();
        assertThatThrownBy(() -> as(other, () -> drafts.get(other, draftId)))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> as(other, () -> drafts.discard(other, draftId)))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThat(as(company, () -> drafts.get(company, draftId)).getStatus())
                .isEqualTo(InvoiceDraft.STATUS_PENDING);
    }

    @Test
    void emitirMarcaElBorradorYNoSePuedeEmitirDosVeces() {
        CompanyId company = CompanyId.random();
        Quote q = quote(company, List.of(line("Servicio", "1", "100000", false)));
        as(company, () -> crm.acceptQuote(q.getId()));
        InvoiceDraft d = as(company, () -> drafts.list(company, null)).get(0);

        // Folio explícito: la prueba no depende de un CAF cargado.
        Invoice invoice = Invoice.create(company, InvoiceType.FACTURA_ELECTRONICA, 900001L, "77777777-7",
                "76987654-3", "Empresa SpA", LocalDate.now(), new BigDecimal("100000"), new BigDecimal("19000"),
                new BigDecimal("119000"), BigDecimal.ZERO, BigDecimal.ZERO, Invoice.ORIGIN_MANUAL,
                TransactionType.SALE, List.of(new InvoiceLine(1, "Servicio", null, BigDecimal.ONE,
                        new BigDecimal("100000"), new BigDecimal("100000"), "UN")));

        Invoice saved = as(company, () -> drafts.emit(company, d.getId(), invoice, false));

        InvoiceDraft after = as(company, () -> drafts.get(company, d.getId()));
        assertThat(after.getStatus()).isEqualTo(InvoiceDraft.STATUS_EMITTED);
        assertThat(after.getInvoiceId()).isEqualTo(saved.getId());
        assertThat(invoicesOf(company)).isEqualTo(1);

        assertThatThrownBy(() -> as(company, () -> drafts.emit(company, d.getId(), invoice, false)))
                .isInstanceOf(ConflictException.class)
                .satisfies(e -> assertThat(((ConflictException) e).getErrorCode())
                        .isEqualTo(ErrorCodes.INVOICE_DRAFT_ALREADY_EMITTED));
        assertThat(invoicesOf(company)).isEqualTo(1);
    }

    @Test
    void tipoQueNoCorrespondeALasLineasSeRechazaSinEmitir() {
        CompanyId company = CompanyId.random();
        Quote q = quote(company, List.of(line("Servicio", "1", "100000", false)));
        as(company, () -> crm.acceptQuote(q.getId()));
        InvoiceDraft d = as(company, () -> drafts.list(company, null)).get(0);
        Invoice exenta = Invoice.create(company, InvoiceType.FACTURA_NO_AFECTA_O_EXENTA_ELECTRONICA, 900002L,
                "77777777-7", "76987654-3", "Empresa SpA", LocalDate.now(), BigDecimal.ZERO, BigDecimal.ZERO,
                new BigDecimal("100000"), BigDecimal.ZERO, BigDecimal.ZERO, Invoice.ORIGIN_MANUAL,
                TransactionType.SALE, List.of());

        // Las líneas del documento revisado son afectas: no puede salir como 34.
        assertThatThrownBy(() -> as(company, () -> drafts.emit(company, d.getId(), exenta, false)))
                .isInstanceOf(UnprocessableEntityException.class)
                .satisfies(e -> assertThat(((UnprocessableEntityException) e).getErrorCode())
                        .isEqualTo(ErrorCodes.INVOICE_DRAFT_TYPE_MISMATCH));
        assertThat(invoicesOf(company)).isZero();
        assertThat(as(company, () -> drafts.get(company, d.getId())).isPending()).isTrue();
    }

    @Test
    void descartadoNoSeEmite() {
        CompanyId company = CompanyId.random();
        Quote q = quote(company, List.of(line("Servicio", "1", "100000", false)));
        as(company, () -> crm.acceptQuote(q.getId()));
        UUID id = as(company, () -> drafts.list(company, null)).get(0).getId();

        as(company, () -> drafts.discard(company, id));

        assertThatThrownBy(() -> as(company, () -> drafts.discard(company, id)))
                .isInstanceOf(ConflictException.class);
        assertThat(as(company, () -> drafts.list(company, InvoiceDraft.STATUS_PENDING))).isEmpty();
    }
}
