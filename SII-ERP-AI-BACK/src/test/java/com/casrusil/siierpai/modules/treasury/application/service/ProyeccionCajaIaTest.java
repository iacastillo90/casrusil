package com.casrusil.siierpai.modules.treasury.application.service;

import com.casrusil.siierpai.modules.accounting.application.service.CashFlowProjectionService;
import com.casrusil.siierpai.modules.accounting.application.service.CashFlowProjectionService.CashFlowProjection;
import com.casrusil.siierpai.modules.accounting.application.service.DefaultAccountResolver;
import com.casrusil.siierpai.modules.accounting.application.service.InvoiceDueDatePolicy;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.model.EntryType;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountRepository;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.accounting.domain.service.AccountingEntryService;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.model.PaymentStatus;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository;
import com.casrusil.siierpai.modules.treasury.domain.port.in.TreasuryAiPredictorUseCase.AiForecastReport;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * H6: la proyección mensual que usa el contexto de la IA
 * ({@link CashFlowProjectionService#projectCashFlow}) es la misma proyección de /treasury
 * ({@link TreasuryAiPredictorServiceImpl}), con la regla B34. Datos de la auditoría v6
 * (ventas 101 a 105 y compras 5001 a 5003, del 1 al 5 de diciembre de 2026, sin saldo de
 * caja), consultados el 08-12, plazo de pago 30 días.
 */
class ProyeccionCajaIaTest {

    private final InvoiceRepository invoices = mock(InvoiceRepository.class);
    private final AccountingEntryService ledger = mock(AccountingEntryService.class);
    private final AccountRepository accounts = mock(AccountRepository.class);
    private final DefaultAccountResolver resolver = mock(DefaultAccountResolver.class);
    private final AccountingEntryRepository entries = mock(AccountingEntryRepository.class);
    private final CompanyId company = CompanyId.random();
    private final List<Invoice> docs = new ArrayList<>();
    private final List<Invoice> unposted = new ArrayList<>();
    private TreasuryAiPredictorServiceImpl treasury;
    private CashFlowProjectionService projections;

    @BeforeEach
    void setUp() {
        when(accounts.findByCode(any(), any())).thenReturn(Optional.empty());
        when(resolver.resolve(any(), any())).thenThrow(new IllegalStateException("sin cuenta"));
        when(invoices.findByCompanyId(company)).thenReturn(docs);
        when(entries.findByCompanyId(company)).thenAnswer(inv -> {
            List<AccountingEntry> all = new ArrayList<>();
            docs.stream().filter(d -> !unposted.contains(d)).forEach(d -> all.add(posting(d)));
            return all;
        });
        Clock clock = Clock.fixed(LocalDate.parse("2026-12-08").atStartOfDay(ZoneId.systemDefault()).toInstant(),
                ZoneId.systemDefault());
        treasury = new TreasuryAiPredictorServiceImpl(invoices, ledger, accounts, resolver, entries,
                new InvoiceDueDatePolicy(30), clock);
        projections = new CashFlowProjectionService(invoices, treasury);
    }

    private void auditoriaV6() {
        docs.add(doc(101, "2026-12-01", TransactionType.SALE, 1_190_000));
        docs.add(doc(102, "2026-12-02", TransactionType.SALE, 2_975_000));
        docs.add(doc(103, "2026-12-03", TransactionType.SALE, 416_500));
        docs.add(doc(104, "2026-12-04", TransactionType.SALE, 4_998_000));
        docs.add(doc(105, "2026-12-05", TransactionType.SALE, 928_200));
        docs.add(doc(5001, "2026-12-01", TransactionType.PURCHASE, 1_428_000));
        docs.add(doc(5002, "2026-12-03", TransactionType.PURCHASE, 714_000));
        docs.add(doc(5003, "2026-12-05", TransactionType.PURCHASE, 2_380_000));
    }

    @Test
    void coincideConLaProyeccionDeTesoreria() {
        auditoriaV6();

        CashFlowProjection p = projections.projectCashFlow(company, 3);
        AiForecastReport t = treasury.predictCashFlow(company, 90);

        assertThat(p.dataAvailable()).isTrue();
        assertThat(p.horizonDays()).isEqualTo(90);
        assertThat(p.currentBalance()).isEqualByComparingTo(t.currentLiquidity());
        assertThat(p.projectedBalance()).isEqualByComparingTo(t.predictedLiquidity()).isEqualByComparingTo("5985700");
        // Promedios: cobros 10.507.700 y pagos 4.522.000 del horizonte, en 3 meses.
        assertThat(p.avgMonthlyInflow()).isEqualByComparingTo("3502567");
        assertThat(p.avgMonthlyOutflow()).isEqualByComparingTo("1507333");
        // Meses calendario: dic (09 al 31), ene, feb y mar (hasta el 08).
        assertThat(p.monthlyProjections()).extracting(m -> m.month().toString())
                .containsExactly("2026-12", "2027-01", "2027-02", "2027-03");
        var dic = p.monthlyProjections().get(0);
        assertThat(dic.projectedInflow()).isEqualByComparingTo("1190000");
        assertThat(dic.projectedOutflow()).isEqualByComparingTo("1428000");
        assertThat(dic.runningBalance()).isEqualByComparingTo("-238000");
        var ene = p.monthlyProjections().get(1);
        assertThat(ene.projectedInflow()).isEqualByComparingTo("9317700");
        assertThat(ene.projectedOutflow()).isEqualByComparingTo("3094000");
        assertThat(ene.runningBalance()).isEqualByComparingTo("5985700");
        // El 31-12 vencen 101 (cobro 1.190.000) y 5001 (pago 1.428.000): saldo -238.000.
        assertThat(p.hasNegativeMonths()).isTrue();
        assertThat(p.firstNegativeDate()).isEqualTo(LocalDate.parse("2026-12-31"));
        assertThat(p.firstNegativeMonth()).isEqualTo(YearMonth.of(2026, 12));
        assertThat(p.minimumBalance()).isEqualByComparingTo("-238000");
    }

    @Test
    void b34_losDocumentosSinAsientoNoSeSumanYSeInformanAparte() {
        auditoriaV6();
        Invoice f201 = doc(201, "2026-12-08", TransactionType.SALE, 357_000);
        Invoice f202 = doc(202, "2026-12-08", TransactionType.SALE, 357_000);
        docs.add(f201);
        docs.add(f202);
        unposted.add(f201);
        unposted.add(f202);

        CashFlowProjection p = projections.projectCashFlow(company, 3);

        assertThat(p.projectedBalance()).isEqualByComparingTo("5985700");
        assertThat(p.unpostedDocuments()).isEqualTo(2);
        assertThat(p.unpostedReceivables()).isEqualByComparingTo("714000");
        assertThat(p.unpostedPayables()).isEqualByComparingTo("0");
    }

    @Test
    void sinDatosNoHayMontos() {
        CashFlowProjection p = projections.projectCashFlow(company, 3);

        assertThat(p.dataAvailable()).isFalse();
        assertThat(p.monthlyProjections()).isEmpty();
        assertThat(p.currentBalance()).isNull();
        assertThat(p.projectedBalance()).isNull();
        assertThat(p.avgMonthlyInflow()).isNull();
        assertThat(p.avgMonthlyOutflow()).isNull();
        assertThat(p.hasNegativeMonths()).isFalse();
        assertThat(p.message()).startsWith("No hay datos para proyectar");
    }

    @Test
    void soloDocumentosSinAsientoTambienEsSinDatos() {
        Invoice f201 = doc(201, "2026-12-08", TransactionType.SALE, 357_000);
        docs.add(f201);
        unposted.add(f201);

        CashFlowProjection p = projections.projectCashFlow(company, 3);

        assertThat(p.dataAvailable()).isFalse();
        assertThat(p.unpostedDocuments()).isEqualTo(1);
        assertThat(p.unpostedReceivables()).isEqualByComparingTo("357000");
    }

    private AccountingEntry posting(Invoice invoice) {
        BigDecimal a = invoice.getTotalAmount();
        boolean sale = invoice.getTransactionType() == TransactionType.SALE;
        return new AccountingEntry(UUID.randomUUID(), company, invoice.getDate(), "Factura " + invoice.getFolio(),
                null, sale ? "SALE" : "PURCHASE", null, null, null, null, "POSTED",
                sale ? List.of(AccountingEntryLine.debit("110501", "Clientes", a), AccountingEntryLine.credit("4101", "Ventas", a))
                        : List.of(AccountingEntryLine.debit("5101", "Compras", a), AccountingEntryLine.credit("210101", "Proveedores", a)),
                EntryType.NORMAL, invoice.getId());
    }

    private Invoice doc(long folio, String date, TransactionType tx, long total) {
        LocalDate d = LocalDate.parse(date);
        boolean purchase = tx == TransactionType.PURCHASE;
        return new Invoice(UUID.randomUUID(), company, InvoiceType.FACTURA_ELECTRONICA, folio,
                purchase ? "79444444-7" : "76111111-6", purchase ? "76111111-6" : "78333333-3", "Contraparte", d,
                null, BigDecimal.valueOf(total), BigDecimal.ZERO,
                BigDecimal.valueOf(total), BigDecimal.ZERO, BigDecimal.ZERO, Invoice.ORIGIN_MANUAL, tx,
                PaymentStatus.PENDING, Collections.emptyList(), "CLP");
    }
}
