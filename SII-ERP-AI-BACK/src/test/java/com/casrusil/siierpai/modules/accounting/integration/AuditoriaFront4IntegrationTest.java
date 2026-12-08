package com.casrusil.siierpai.modules.accounting.integration;

import com.casrusil.siierpai.modules.accounting.application.service.PartnerLedgerService;
import com.casrusil.siierpai.modules.accounting.application.service.ReportingService;
import com.casrusil.siierpai.modules.accounting.domain.dto.IncomeStatementReportDTO;
import com.casrusil.siierpai.modules.accounting.domain.dto.PartnerSummaryDTO;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.model.EntryType;
import com.casrusil.siierpai.modules.accounting.domain.model.F29Report;
import com.casrusil.siierpai.modules.accounting.domain.model.PartnerType;
import com.casrusil.siierpai.modules.accounting.domain.service.AccountingEntryService;
import com.casrusil.siierpai.modules.accounting.domain.service.F29CalculatorService;
import com.casrusil.siierpai.modules.annual_close.domain.model.CompanyTaxProfile;
import com.casrusil.siierpai.modules.annual_close.domain.model.TaxRegime;
import com.casrusil.siierpai.modules.annual_close.domain.port.CompanyTaxProfileRepositoryPort;
import com.casrusil.siierpai.modules.fees.domain.model.FeeReceipt;
import com.casrusil.siierpai.modules.fees.domain.port.out.FeeReceiptRepository;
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
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Valores esperados de {@code coordinacion/AUDITORIA-FRONT-4.md} ("Datos de prueba"
 * y "Resultados esperados"), diciembre de 2026, como tests (ola 2, B2).
 *
 * <ul>
 * <li>B23: F29 con PPM Pro Pyme 0,25% sobre 8.930.000 = <b>22.325</b> (código 062)
 * y total a pagar <b>1.019.900</b>.</li>
 * <li>B4: estado de resultados sin el aporte de caja en los ingresos operacionales.</li>
 * <li>B7 + B26: Cliente Uno 5.093.200, Cliente Dos 5.414.500 y <b>Proveedor Sur
 * 4.522.000</b>; vencimiento real (no el día de emisión); sin documentos sin asiento.</li>
 * </ul>
 */
@Transactional
class AuditoriaFront4IntegrationTest extends BaseIntegrationTest {

    private static final YearMonth DIC_2026 = YearMonth.of(2026, 12);
    private static final String CLIENTE_UNO = "78333333-3";
    private static final String CLIENTE_DOS = "77222222-2";
    private static final String PROVEEDOR_SUR = "79444444-7";

    @Autowired private CompanyRepository companyRepository;
    @Autowired private CreateInvoiceUseCase createInvoiceUseCase;
    @Autowired private F29CalculatorService f29CalculatorService;
    @Autowired private ReportingService reportingService;
    @Autowired private PartnerLedgerService partnerLedgerService;
    @Autowired private AccountingEntryService accountingEntryService;
    @Autowired private CompanyTaxProfileRepositoryPort taxProfiles;
    @Autowired private FeeReceiptRepository feeReceiptRepository;

    private CompanyId company;
    private String ownRut;

    @BeforeEach
    void seed() {
        String stamp = UUID.randomUUID().toString().substring(0, 8);
        ownRut = "76111111-" + stamp.charAt(0);
        company = companyRepository.save(Company.create(ownRut, "Comercial Andes " + stamp,
                "andes-" + stamp + "@example.com")).getId();

        CompanyContext.runInCompanyContext(company, () -> {
            // Ventas 33, folios 101 a 105: neto 8.830.000, IVA 1.677.700, total 10.507.700
            sale(101, "2026-12-01", CLIENTE_UNO, "Cliente Uno Ltda", 1_000_000, 190_000, 1_190_000);
            sale(102, "2026-12-02", CLIENTE_UNO, "Cliente Uno Ltda", 2_500_000, 475_000, 2_975_000);
            sale(103, "2026-12-03", CLIENTE_DOS, "Cliente Dos SpA", 350_000, 66_500, 416_500);
            sale(104, "2026-12-04", CLIENTE_DOS, "Cliente Dos SpA", 4_200_000, 798_000, 4_998_000);
            sale(105, "2026-12-05", CLIENTE_UNO, "Cliente Uno Ltda", 780_000, 148_200, 928_200);
            // Compras 33, folios 5001 a 5003: neto 3.800.000, IVA 722.000, total 4.522.000
            purchase(5001, "2026-12-01", 1_200_000, 228_000, 1_428_000);
            purchase(5002, "2026-12-03", 600_000, 114_000, 714_000);
            purchase(5003, "2026-12-05", 2_000_000, 380_000, 2_380_000);
            // Caja: aporte de caja chica +500.000, útiles −45.990, movilización −12.500
            cash("2026-12-02", "Aporte caja chica", "110101", "4201", 500_000);
            cash("2026-12-03", "Útiles de oficina", "5299", "110101", 45_990);
            cash("2026-12-04", "Movilización", "5299", "110101", 12_500);
        });
    }

    @Test
    void b23_f29ConPpmDesdeElPerfilTributario() {
        taxProfiles.save(CompanyTaxProfile.builder().companyId(company.getValue().toString())
                .regime(TaxRegime.REGIME_14D3_PROPYME_GENERAL).ppmRate(new BigDecimal("0.0025")).build());
        CompanyContext.runInCompanyContext(company, () -> {
            // Agregados durante la auditoría: venta importada folio 106 (neto 100.000)
            sale(106, "2026-12-06", CLIENTE_DOS, "Cliente Dos SpA", 100_000, 19_000, 119_000);
            // y dos boletas de honorarios: retención 15.250 + 7.625 = 22.875
            fee(1, "2026-12-03", 100_000, 15_250);
            fee(2, "2026-12-04", 50_000, 7_625);
        });

        F29Report f29 = f29CalculatorService.calculateF29(company, DIC_2026);

        assertThat(line(f29, "538")).isEqualByComparingTo("1696700");
        assertThat(line(f29, "520")).isEqualByComparingTo("722000");
        assertThat(line(f29, "089")).isEqualByComparingTo("974700");
        assertThat(line(f29, "151")).isEqualByComparingTo("22875");
        assertThat(line(f29, "563")).isEqualByComparingTo("8930000");
        assertThat(line(f29, "062")).isEqualByComparingTo("22325");
        assertThat(f29.ppmAmount()).isEqualByComparingTo("22325");
        assertThat(f29.ppmRate()).isEqualByComparingTo("0.0025");
        // Sin PPM el total era 997.575; con PPM, 1.019.900.
        assertThat(f29.totalPayable()).isEqualByComparingTo("1019900");
        assertThat(f29.warnings()).isEmpty();
    }

    @Test
    void b23_sinPerfilTributarioNoInventaPpmYLoAdvierte() {
        F29Report f29 = f29CalculatorService.calculateF29(company, DIC_2026);

        assertThat(f29.ppmAmount()).isEqualByComparingTo("0");
        assertThat(f29.details()).noneMatch(l -> "062".equals(l.code()));
        assertThat(f29.totalPayable()).isEqualByComparingTo("955700");
        assertThat(f29.warnings()).anyMatch(w -> w.contains("perfil tributario"));
    }

    @Test
    void b4_estadoDeResultadosSinAporteDeCajaEnIngresosOperacionales() {
        IncomeStatementReportDTO report = incomeStatement(
                () -> reportingService.generateIncomeStatement(DIC_2026.atDay(1), DIC_2026.atEndOfMonth()));

        // Antes: ingresos operacionales 9.330.000 (con el aporte) y margen 99,4%.
        assertThat(report.totalRevenue()).isEqualByComparingTo("8830000");
        assertThat(report.nonOperatingIncome()).isEqualByComparingTo("500000");
        assertThat(report.totalCostOfSales()).isEqualByComparingTo("0");
        assertThat(report.totalOperatingExpenses()).isEqualByComparingTo("58490");
        assertThat(report.operatingIncome()).isEqualByComparingTo("8771510");
        // La utilidad neta sigue cuadrando con el patrimonio del balance (9.271.510).
        assertThat(report.netIncome()).isEqualByComparingTo("9271510");
        // Las compras quedaron en existencias: el estado lo advierte en vez de callar.
        assertThat(report.warnings()).anyMatch(w -> w.contains("costo de ventas"));
    }

    @Test
    void b4_costoDeVentasRegistradoSeRestaDeLaUtilidadBruta() {
        CompanyContext.runInCompanyContext(company, () -> accountingEntryService.recordEntry(new AccountingEntry(
                company, LocalDate.parse("2026-12-06"), "Costo de ventas diciembre", "CV-12", "MANUAL",
                null, null, null, null, "POSTED",
                List.of(AccountingEntryLine.debit("510101", "Costo de Ventas General", new BigDecimal("3800000")),
                        AccountingEntryLine.credit("110399", "Existencias por Clasificar", new BigDecimal("3800000"))),
                EntryType.ADJUSTMENT)));

        IncomeStatementReportDTO report = incomeStatement(
                () -> reportingService.generateIncomeStatement(DIC_2026.atDay(1), DIC_2026.atEndOfMonth()));

        assertThat(report.totalCostOfSales()).isEqualByComparingTo("3800000");
        assertThat(report.grossProfit()).isEqualByComparingTo("5030000");
        assertThat(report.netIncome()).isEqualByComparingTo("5471510");
        assertThat(report.warnings()).noneMatch(w -> w.contains("No hay costo de ventas"));
    }

    @Test
    void b7_b26_cuentasCorrientesConProveedoresYVencimientoReal() {
        // Factura emitida por la empresa: sin aceptación del SII no tiene asiento (B26).
        CompanyContext.runInCompanyContext(company, () -> createInvoiceUseCase.createInvoice(Invoice.create(company,
                InvoiceType.FACTURA_ELECTRONICA, 201L, ownRut, CLIENTE_UNO, "Cliente Uno Ltda",
                LocalDate.parse("2026-12-07"), new BigDecimal("300000"), new BigDecimal("57000"),
                new BigDecimal("357000"), BigDecimal.ZERO, BigDecimal.ZERO, Invoice.ORIGIN_MANUAL,
                TransactionType.SALE,
                List.of(new InvoiceLine(1, "Servicio", null, BigDecimal.ONE, new BigDecimal("300000"),
                        new BigDecimal("300000"), "UN")))));

        List<PartnerSummaryDTO> all = partnerLedgerService.getSummaries(company);

        assertThat(summary(all, CLIENTE_UNO, PartnerType.CUSTOMER).totalDebt()).isEqualByComparingTo("5093200");
        assertThat(summary(all, CLIENTE_UNO, PartnerType.CUSTOMER).pendingInvoices()).isEqualTo(3);
        assertThat(summary(all, CLIENTE_DOS, PartnerType.CUSTOMER).totalDebt()).isEqualByComparingTo("5414500");
        PartnerSummaryDTO sur = summary(all, PROVEEDOR_SUR, PartnerType.SUPPLIER);
        assertThat(sur.totalDebt()).isEqualByComparingTo("4522000");
        assertThat(sur.name()).isEqualTo("Proveedor Sur SA");
        assertThat(sur.pendingInvoices()).isEqualTo(3);

        // Vencimiento: sin FchVenc, plazo legal de 30 días desde la emisión (no el mismo día).
        var movements = partnerLedgerService.getMovements(company, PROVEEDOR_SUR);
        assertThat(movements).hasSize(3);
        assertThat(movements.get(0).date()).isEqualTo(LocalDate.parse("2026-12-01"));
        assertThat(movements.get(0).dueDate()).isEqualTo(LocalDate.parse("2026-12-31"));
        assertThat(movements.get(0).dueDateSource()).isEqualTo(PartnerLedgerService.DUE_SOURCE_LEGAL);
        assertThat(movements.get(2).balanceAfter()).isEqualByComparingTo("4522000");

        // Filtro por tipo
        assertThat(partnerLedgerService.getSummaries(company, PartnerType.SUPPLIER))
                .extracting(PartnerSummaryDTO::rut).containsExactly(PROVEEDOR_SUR);
    }

    // ------------------------------------------------------------------

    private void sale(long folio, String date, String rut, String name, long net, long tax, long total) {
        createInvoiceUseCase.createInvoice(Invoice.create(company, InvoiceType.FACTURA_ELECTRONICA, folio, ownRut,
                rut, name, LocalDate.parse(date), BigDecimal.valueOf(net), BigDecimal.valueOf(tax),
                BigDecimal.valueOf(total), BigDecimal.ZERO, BigDecimal.ZERO, Invoice.ORIGIN_SII,
                TransactionType.SALE, Collections.emptyList()));
    }

    private void purchase(long folio, String date, long net, long tax, long total) {
        createInvoiceUseCase.createInvoice(Invoice.create(company, InvoiceType.FACTURA_ELECTRONICA, folio,
                PROVEEDOR_SUR, ownRut, "Proveedor Sur SA", LocalDate.parse(date), BigDecimal.valueOf(net),
                BigDecimal.valueOf(tax), BigDecimal.valueOf(total), BigDecimal.ZERO, BigDecimal.ZERO,
                Invoice.ORIGIN_SII, TransactionType.PURCHASE, Collections.emptyList()));
    }

    private void cash(String date, String description, String debitAccount, String creditAccount, long amount) {
        BigDecimal value = BigDecimal.valueOf(amount);
        accountingEntryService.recordEntry(new AccountingEntry(company, LocalDate.parse(date), description,
                null, "TREASURY", null, null, null, null, "POSTED",
                List.of(AccountingEntryLine.debit(debitAccount, "Cuenta " + debitAccount, value),
                        AccountingEntryLine.credit(creditAccount, "Cuenta " + creditAccount, value)),
                EntryType.NORMAL));
    }

    private void fee(long folio, String date, long gross, long retention) {
        feeReceiptRepository.save(FeeReceipt.create(company, folio, "15555555-5", ownRut, "Prestador " + folio,
                LocalDate.parse(date), BigDecimal.valueOf(gross), BigDecimal.valueOf(retention),
                BigDecimal.valueOf(gross - retention)));
    }

    private IncomeStatementReportDTO incomeStatement(
            java.util.concurrent.Callable<IncomeStatementReportDTO> call) {
        try {
            return ScopedValue.where(CompanyContext.COMPANY_ID, company).call(call);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static PartnerSummaryDTO summary(List<PartnerSummaryDTO> all, String rut, PartnerType type) {
        return all.stream().filter(s -> rut.equals(s.rut()) && type.name().equals(s.partnerType())).findFirst()
                .orElseThrow(() -> new AssertionError("Sin cuenta corriente para " + rut + " (" + type + "): " + all));
    }

    private static BigDecimal line(F29Report report, String code) {
        return report.details().stream().filter(l -> code.equals(l.code())).findFirst()
                .map(F29Report.F29Line::amount)
                .orElseThrow(() -> new AssertionError("Sin línea " + code + " en " + report.details()));
    }
}
