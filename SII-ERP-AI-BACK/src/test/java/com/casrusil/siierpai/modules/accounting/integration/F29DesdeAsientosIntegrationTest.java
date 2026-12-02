package com.casrusil.siierpai.modules.accounting.integration;

import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.EntryType;
import com.casrusil.siierpai.modules.accounting.domain.model.F29Report;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.accounting.domain.service.F29CalculatorService;
import com.casrusil.siierpai.modules.invoicing.domain.event.InvoiceSiiAcceptedEvent;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceLine;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.CreateInvoiceUseCase;
import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import com.casrusil.siierpai.shared.test.BaseIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Criterio de aceptación de la ronda P2: las facturas registradas generan
 * asientos y el F29 sale de esos asientos.
 *
 * <ul>
 * <li>Dataset de {@code coordinacion/evals-ia/casos.md} (el de AUDITORIA-BACKEND
 * §7): débito 76.000 − crédito 45.600 = <b>30.400</b>, con una factura exenta
 * que NO debe castigar el crédito.</li>
 * <li>Dataset de {@code coordinacion/AUDITORIA-FRONT-3.md} ("Resultados
 * esperados"): 538 = 1.677.700, 520 = 722.000, 89 = 955.700, 503 = 8.830.000;
 * 8 asientos con debe = haber = 15.029.700.</li>
 * </ul>
 */
@Transactional
class F29DesdeAsientosIntegrationTest extends BaseIntegrationTest {

    private static final YearMonth NOV_2026 = YearMonth.of(2026, 11);

    @Autowired private CompanyRepository companyRepository;
    @Autowired private CreateInvoiceUseCase createInvoiceUseCase;
    @Autowired private F29CalculatorService f29CalculatorService;
    @Autowired private AccountingEntryRepository accountingEntryRepository;
    @Autowired private ApplicationEventPublisher eventPublisher;

    private CompanyId company;
    private String ownRut;

    @BeforeEach
    void seed() {
        String stamp = UUID.randomUUID().toString().substring(0, 8);
        ownRut = "76543210-" + stamp.charAt(0);
        // companyRepository.save no publica CompanyCreatedEvent: la empresa parte sin
        // plan de cuentas y el servicio de asientos debe sembrarlo al necesitarlo.
        company = companyRepository.save(Company.create(ownRut, "Auditoria Alfa " + stamp,
                "alfa-" + stamp + "@example.com")).getId();
    }

    @Test
    void datasetEvals_F29Es30400() {
        CompanyContext.runInCompanyContext(company, () -> {
            sale(33, 1001, "2026-11-05", 100_000, 19_000, 119_000);
            sale(33, 1002, "2026-11-18", 250_000, 47_500, 297_500);
            sale(33, 1003, "2026-11-20", 50_000, 9_500, 59_500);
            sale(34, 1004, "2026-11-22", 50_000, 0, 50_000);
            purchase(33, 5001, "2026-11-10", "Proveedor Insumos SpA", 40_000, 7_600, 47_600);
            purchase(33, 5002, "2026-11-12", "Proveedor Grande SpA", 200_000, 38_000, 238_000);
        });

        F29Report f29 = f29CalculatorService.calculateF29(company, NOV_2026);

        assertThat(f29.vatDebit()).isEqualByComparingTo("76000");
        assertThat(f29.vatCredit()).isEqualByComparingTo("45600");
        assertThat(f29.vatPayable()).isEqualByComparingTo("30400");
        assertThat(f29.totalSalesTaxable()).isEqualByComparingTo("400000");
        assertThat(f29.totalSalesExempt()).isEqualByComparingTo("50000");
        assertThat(f29.totalPurchasesTaxable()).isEqualByComparingTo("240000");
        assertThat(line(f29, "089")).isEqualByComparingTo("30400");
        assertThat(line(f29, "520")).isEqualByComparingTo("45600");
        assertThat(accountingEntryRepository.findByCompanyId(company)).hasSize(6);
    }

    @Test
    void datasetAuditoriaFront3_F29YLibroDiario() {
        CompanyContext.runInCompanyContext(company, () -> {
            sale(33, 101, "2026-11-03", 1_000_000, 190_000, 1_190_000);
            sale(33, 102, "2026-11-07", 2_500_000, 475_000, 2_975_000);
            sale(33, 103, "2026-11-12", 350_000, 66_500, 416_500);
            sale(33, 104, "2026-11-18", 4_200_000, 798_000, 4_998_000);
            sale(33, 105, "2026-11-24", 780_000, 148_200, 928_200);
            purchase(33, 5001, "2026-11-05", "Proveedor Sur SA", 1_200_000, 228_000, 1_428_000);
            purchase(33, 5002, "2026-11-10", "Proveedor Sur SA", 600_000, 114_000, 714_000);
            purchase(33, 5003, "2026-11-20", "Proveedor Sur SA", 2_000_000, 380_000, 2_380_000);
        });

        F29Report f29 = f29CalculatorService.calculateF29(company, NOV_2026);
        assertThat(line(f29, "538")).isEqualByComparingTo("1677700");
        assertThat(line(f29, "520")).isEqualByComparingTo("722000");
        assertThat(line(f29, "089")).isEqualByComparingTo("955700");
        assertThat(line(f29, "503")).isEqualByComparingTo("8830000");

        List<AccountingEntry> entries = accountingEntryRepository.findByCompanyId(company);
        assertThat(entries).hasSize(8);
        BigDecimal debit = entries.stream().map(AccountingEntry::getTotalDebit).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(debit).isEqualByComparingTo("15029700");
        // fecha contable = fecha de emisión (no la fecha de hoy)
        assertThat(entries).extracting(AccountingEntry::getEntryDate)
                .allMatch(d -> YearMonth.from(d).equals(NOV_2026));
    }

    @Test
    void idempotente_unDocumentoNuncaGeneraDosAsientos() {
        Invoice[] saved = new Invoice[1];
        CompanyContext.runInCompanyContext(company, () -> {
            saved[0] = purchase(33, 7001, "2026-11-05", "Proveedor Sur SA", 100_000, 19_000, 119_000);
            // un segundo aviso del mismo documento (p. ej. aceptación o reintento)
            eventPublisher.publishEvent(new InvoiceSiiAcceptedEvent(saved[0]));
            eventPublisher.publishEvent(new InvoiceSiiAcceptedEvent(saved[0]));
        });
        assertThat(accountingEntryRepository.findBySourceDocument(company, saved[0].getId())).hasSize(1);
    }

    /**
     * Antes la deduplicación era solo por folio: la compra con folio 101 quedaba sin
     * asiento si ya existía la venta 101. (Con el mismo tipo DTE hoy lo impide el
     * índice uk_invoices_company_type_folio de invoicing, que no incluye al emisor:
     * anotado para A2.)
     */
    @Test
    void compraYVentaConElMismoFolio_tienenCadaUnaSuAsiento() {
        CompanyContext.runInCompanyContext(company, () -> {
            sale(33, 101, "2026-11-03", 1_000, 190, 1_190);
            purchase(34, 101, "2026-11-04", "Proveedor Sur SA", 2_000, 0, 2_000);
        });
        assertThat(accountingEntryRepository.findByCompanyId(company)).hasSize(2);
    }

    @Test
    void notaDeCreditoDeVenta_restaDebitoFiscal() {
        CompanyContext.runInCompanyContext(company, () -> {
            sale(33, 201, "2026-11-03", 100_000, 19_000, 119_000);
            sale(61, 1, "2026-11-04", 20_000, 3_800, 23_800);
        });
        F29Report f29 = f29CalculatorService.calculateF29(company, NOV_2026);
        assertThat(f29.vatDebit()).isEqualByComparingTo("15200");
        assertThat(f29.totalSalesTaxable()).isEqualByComparingTo("80000");
    }

    @Test
    void ventaEmitidaPorLaEmpresa_esperaAceptacionDelSii() {
        Invoice[] saved = new Invoice[1];
        CompanyContext.runInCompanyContext(company, () -> {
            Invoice invoice = Invoice.create(company, InvoiceType.FACTURA_ELECTRONICA, 301L, ownRut, "78333333-3",
                    "Mi Empresa", LocalDate.parse("2026-11-03"), new BigDecimal("100000"), new BigDecimal("19000"),
                    new BigDecimal("119000"), BigDecimal.ZERO, BigDecimal.ZERO, Invoice.ORIGIN_MANUAL,
                    TransactionType.SALE,
                    List.of(new InvoiceLine(1, "Servicio", null, BigDecimal.ONE, new BigDecimal("100000"),
                            new BigDecimal("100000"), "UN")));
            saved[0] = createInvoiceUseCase.createInvoice(invoice);
        });
        assertThat(accountingEntryRepository.findBySourceDocument(company, saved[0].getId())).isEmpty();

        CompanyContext.runInCompanyContext(company,
                () -> eventPublisher.publishEvent(new InvoiceSiiAcceptedEvent(saved[0])));
        List<AccountingEntry> entries = accountingEntryRepository.findBySourceDocument(company, saved[0].getId());
        assertThat(entries).hasSize(1);
        assertThat(entries.get(0).getType()).isEqualTo(EntryType.SALE);
        assertThat(entries.get(0).getEntryDate()).isEqualTo(LocalDate.parse("2026-11-03"));
    }

    private Invoice sale(int type, long folio, String date, long net, long tax, long total) {
        Invoice invoice = Invoice.create(company, InvoiceType.fromCode(type), folio, ownRut, "78333333-3",
                "Cliente Uno Ltda", LocalDate.parse(date), BigDecimal.valueOf(net), BigDecimal.valueOf(tax),
                BigDecimal.valueOf(total), BigDecimal.ZERO, BigDecimal.ZERO, Invoice.ORIGIN_MANUAL,
                TransactionType.SALE, Collections.emptyList());
        return createInvoiceUseCase.createInvoice(invoice);
    }

    private Invoice purchase(int type, long folio, String date, String supplier, long net, long tax, long total) {
        Invoice invoice = Invoice.create(company, InvoiceType.fromCode(type), folio, "79444444-7", ownRut,
                supplier, LocalDate.parse(date), BigDecimal.valueOf(net), BigDecimal.valueOf(tax),
                BigDecimal.valueOf(total), BigDecimal.ZERO, BigDecimal.ZERO, Invoice.ORIGIN_SII,
                TransactionType.PURCHASE, Collections.emptyList());
        return createInvoiceUseCase.createInvoice(invoice);
    }

    private static BigDecimal line(F29Report report, String code) {
        return report.details().stream().filter(l -> code.equals(l.code())).findFirst()
                .map(F29Report.F29Line::amount).orElse(BigDecimal.ZERO);
    }
}
