package com.casrusil.siierpai.auditoria.v8;

import com.casrusil.siierpai.modules.accounting.domain.model.Account;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountType;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.model.EntryType;
import com.casrusil.siierpai.modules.accounting.domain.model.F29Report;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountRepository;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.accounting.domain.service.AnomalyDetectionService;
import com.casrusil.siierpai.modules.accounting.domain.service.BalanceSheetService;
import com.casrusil.siierpai.modules.accounting.domain.service.F29CalculatorService;
import com.casrusil.siierpai.modules.annual_close.application.service.F22DraftService;
import com.casrusil.siierpai.modules.annual_close.application.service.IDPCCalculatorService;
import com.casrusil.siierpai.modules.annual_close.application.service.RLICalculatorService;
import com.casrusil.siierpai.modules.annual_close.domain.dto.AnnualCloseResponse;
import com.casrusil.siierpai.modules.annual_close.domain.model.CompanyTaxProfile;
import com.casrusil.siierpai.modules.annual_close.domain.model.TaxRegime;
import com.casrusil.siierpai.modules.annual_close.domain.port.CompanyTaxProfileRepositoryPort;
import com.casrusil.siierpai.modules.annual_close.domain.port.TaxAdjustmentRepositoryPort;
import com.casrusil.siierpai.modules.fees.domain.port.out.FeeReceiptRepository;
import com.casrusil.siierpai.modules.integration_chile_data.domain.port.out.LegalParameterProvider;
import com.casrusil.siierpai.modules.payroll.domain.model.Employee;
import com.casrusil.siierpai.modules.payroll.domain.model.PayrollLegalRates;
import com.casrusil.siierpai.modules.payroll.domain.model.PayrollPeriod;
import com.casrusil.siierpai.modules.payroll.domain.model.PayrollVariables;
import com.casrusil.siierpai.modules.payroll.domain.model.Payslip;
import com.casrusil.siierpai.modules.payroll.domain.service.PayslipCalculator;
import com.casrusil.siierpai.modules.payroll.support.InMemoryLegalParameters;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Auditoría v8 — A4 (corrección tributaria, contable y de remuneraciones).
 *
 * <p>Cada prueba lleva el id del hallazgo de coordinacion/produccion/TRIBUTARIO.md y
 * afirma el valor CORRECTO calculado a mano. Las que fallan hoy reproducen el hallazgo;
 * al corregirlo deben pasar sin cambios. Datos 100 % sintéticos.</p>
 *
 * <p>Ejecutar: coordinacion/produccion/tributario/scripts/correr-pruebas.sh</p>
 */
class AuditoriaV8TributarioTest {

    // ------------------------------------------------------------------
    // Remuneraciones
    // ------------------------------------------------------------------

    private static final BigDecimal UF_NOV = new BigDecimal("41439.89");
    private static final BigDecimal UTM_NOV = new BigDecimal("72440");
    private static final BigDecimal UTM_DIC = new BigDecimal("72802");

    private Payslip liquidacionNov2026() {
        Employee e = Employee.builder().id(1L).companyId("c").rut("11111111-1").fullName("Prueba Sintetica Uno")
                .baseSalary(new BigDecimal("1400000")).afp("Habitat").healthSystem("Fonasa")
                .contractType("INDEFINIDO").hireDate(LocalDate.of(2022, 3, 1)).familyLoads(0)
                .mealAllowance(new BigDecimal("50000")).transportAllowance(new BigDecimal("40000")).build();
        PayrollPeriod p = PayrollPeriod.builder().id(1L).companyId("c").period(YearMonth.of(2026, 11))
                .ufValue(UF_NOV).utmValue(UTM_NOV).build();
        PayrollLegalRates rates = PayrollLegalRates.load(new InMemoryLegalParameters(), LocalDate.of(2026, 11, 1));
        return new PayslipCalculator().calculate(e, p, new PayrollVariables(1L, 30, new BigDecimal("5"), null), rates);
    }

    /**
     * TRB-18 (P0). Desde el 01-08-2026 la Cotización con Rentabilidad Protegida es 0,9 %
     * (Superintendencia de Pensiones). Imponible 1.677.448 × 0,9 % = 15.097,03 → 15.097.
     * Hoy V9 carga 0,19 % (0,90 − 0,71, derivado) y la liquidación da 3.187.
     */
    @Test
    void TRB18_rentabilidadProtegidaEs09PorCiento() {
        Payslip p = liquidacionNov2026();
        assertThat(p.getTaxableIncome()).isEqualByComparingTo("1677448");
        assertThat(p.getEmployerProtectedReturn()).isEqualByComparingTo("15097");
    }

    /**
     * TRB-18 (P0). Aporte total del empleador Ley 21.735 + SIS desde ago-2026 = 3,5 %:
     * 0,1 % CI 1.677 + 0,9 % CRP 15.097 + 0,71 % CEV 11.910 + 1,79 % SIS 30.026 = 58.710.
     */
    @Test
    void TRB18_aporteEmpleadorTotalEs35PorCiento() {
        Payslip p = liquidacionNov2026();
        BigDecimal total = p.getEmployerAfpIndividual().add(p.getEmployerProtectedReturn())
                .add(p.getEmployerLifeExpectancy()).add(p.getEmployerSis());
        assertThat(total).isEqualByComparingTo("58710");
    }

    /**
     * Regresión (debe pasar). Impuesto único dic-2026, UTM $72.802 (SII impuesto2026.htm):
     * base 1.500.000 en tramo 2 → 1.500.000 × 0,04 − 39.313,08 = 20.686,92 → 20.687.
     */
    @Test
    void REG_impuestoUnicoDiciembre2026() {
        Employee e = Employee.builder().id(2L).companyId("c").rut("22222222-2").fullName("Prueba Sintetica Dos")
                .baseSalary(new BigDecimal("1500000")).afp("Habitat").healthSystem("Fonasa")
                .contractType("INDEFINIDO").hireDate(LocalDate.of(2020, 1, 1)).familyLoads(0).build();
        PayrollPeriod p = PayrollPeriod.builder().id(2L).companyId("c").period(YearMonth.of(2026, 12))
                .ufValue(UF_NOV).utmValue(UTM_DIC).build();
        PayrollLegalRates rates = PayrollLegalRates.load(new InMemoryLegalParameters(), LocalDate.of(2026, 12, 1));
        PayslipCalculator calc = new PayslipCalculator();
        Payslip s = calc.calculate(e, p, PayrollVariables.none(2L), rates);
        // Se aísla el impuesto: base tributable conocida (no depende de AFP/salud).
        BigDecimal tax = s.getSingleTax();
        BigDecimal expected = s.getTaxBase().multiply(new BigDecimal("0.04"))
                .subtract(new BigDecimal("0.54").multiply(UTM_DIC)).setScale(0, java.math.RoundingMode.HALF_UP);
        assertThat(tax).isEqualByComparingTo(expected);
    }

    // ------------------------------------------------------------------
    // F29
    // ------------------------------------------------------------------

    private final CompanyId company = CompanyId.random();

    private AccountingEntry venta(LocalDate d, long net, long vat) {
        List<AccountingEntryLine> l = new ArrayList<>();
        l.add(AccountingEntryLine.debit("110501", "Clientes", BigDecimal.valueOf(net + vat)));
        l.add(AccountingEntryLine.credit("410101", "Ventas", BigDecimal.valueOf(net)));
        l.add(AccountingEntryLine.credit("210401", "IVA DF", BigDecimal.valueOf(vat)));
        return new AccountingEntry(company, d, "Venta", "1", "INVOICE", "1-9", "Cliente", "33", "1", "POSTED", l,
                EntryType.SALE);
    }

    private AccountingEntry compra(LocalDate d, long net, long vat) {
        return new AccountingEntry(company, d, "Compra", "2", "INVOICE", "2-7", "Proveedor", "33", "2", "POSTED",
                List.of(AccountingEntryLine.debit("110399", "Existencias", BigDecimal.valueOf(net)),
                        AccountingEntryLine.debit("110801", "IVA CF", BigDecimal.valueOf(vat)),
                        AccountingEntryLine.credit("210101", "Proveedores", BigDecimal.valueOf(net + vat))),
                EntryType.PURCHASE);
    }

    private F29CalculatorService f29(AccountingEntryRepository repo) {
        FeeReceiptRepository fees = mock(FeeReceiptRepository.class);
        when(fees.findByCompanyIdAndIssueDateBetween(any(), any(), any())).thenReturn(List.of());
        return new F29CalculatorService(repo, fees, mock(AnomalyDetectionService.class),
                mock(LegalParameterProvider.class), null);
    }

    /**
     * TRB-03 (P1). En el F29 el código 503 es la CANTIDAD de facturas emitidas y el
     * débito va en 502 (SII, instrucciones F29). Hoy se informa "503 Ventas Netas" con
     * el monto neto 1.000.000.
     */
    @Test
    void TRB03_codigo503EsCantidadDeDocumentos() {
        AccountingEntryRepository repo = mock(AccountingEntryRepository.class);
        when(repo.findByCompanyIdAndEntryDateBetween(any(), any(), any()))
                .thenReturn(List.of(venta(LocalDate.of(2026, 12, 5), 1_000_000, 190_000)));
        F29Report r = f29(repo).calculateF29(company, YearMonth.of(2026, 12));
        assertThat(r.details()).noneMatch(l -> l.code().equals("503")
                && l.amount().compareTo(BigDecimal.valueOf(1_000_000)) == 0);
    }

    /**
     * TRB-01 (P0). Remanente del mes anterior (código 504), reajustado por UTM (SII PF
     * 001_130_1926). Nov-2026: débito 19.000, crédito 95.000 → remanente 76.000 (cód. 77).
     * Dic-2026: débito 190.000, sin compras. 504 = 76.000 / 72.440 × 72.802 = 76.379,8 → 76.380.
     * IVA determinado (89) = 190.000 − 76.380 = 113.620. Hoy el F29 de diciembre da 190.000.
     * (❔ redondeo de la conversión a UTM: confirmar con un contador; ±70 pesos.)
     */
    @Test
    void TRB01_remanenteMesAnteriorSeImputa() {
        AccountingEntryRepository repo = mock(AccountingEntryRepository.class);
        LocalDate novStart = LocalDate.of(2026, 11, 1), novEnd = LocalDate.of(2026, 11, 30);
        LocalDate decStart = LocalDate.of(2026, 12, 1), decEnd = LocalDate.of(2026, 12, 31);
        List<AccountingEntry> nov = List.of(venta(LocalDate.of(2026, 11, 5), 100_000, 19_000),
                compra(LocalDate.of(2026, 11, 6), 500_000, 95_000));
        List<AccountingEntry> dec = List.of(venta(LocalDate.of(2026, 12, 5), 1_000_000, 190_000));
        when(repo.findByCompanyIdAndEntryDateBetween(any(), eq(novStart), eq(novEnd))).thenReturn(nov);
        when(repo.findByCompanyIdAndEntryDateBetween(any(), eq(decStart), eq(decEnd))).thenReturn(dec);
        F29CalculatorService s = f29(repo);
        assertThat(s.calculateF29(company, YearMonth.of(2026, 11)).vatRecoverable()).isEqualByComparingTo("76000");
        F29Report d = s.calculateF29(company, YearMonth.of(2026, 12));
        assertThat(d.vatPayable()).isBetween(new BigDecimal("113550"), new BigDecimal("113690"));
    }

    // ------------------------------------------------------------------
    // F22
    // ------------------------------------------------------------------

    private AccountingEntry asiento(LocalDate d, EntryType t, AccountingEntryLine... lines) {
        return new AccountingEntry(company, d, "Asiento", "x", "MANUAL", null, null, null, null, "POSTED",
                List.of(lines), t);
    }

    private F22DraftService f22(List<AccountingEntry> entries) {
        AccountingEntryRepository repo = mock(AccountingEntryRepository.class);
        when(repo.findByCompanyId(any())).thenReturn(entries);
        AccountRepository accounts = mock(AccountRepository.class);
        when(accounts.findByCode(any(), anyString())).thenAnswer(inv -> {
            String code = inv.getArgument(1);
            AccountType type = switch (code.charAt(0)) {
                case '1' -> AccountType.ASSET;
                case '2' -> AccountType.LIABILITY;
                case '3' -> AccountType.EQUITY;
                case '4' -> AccountType.REVENUE;
                default -> AccountType.EXPENSE;
            };
            String name = code.equals("3302") ? "Utilidad del Ejercicio" : "Cuenta " + code;
            return Optional.of(new Account(company, code, name, type, name));
        });
        CompanyTaxProfileRepositoryPort profiles = mock(CompanyTaxProfileRepositoryPort.class);
        when(profiles.findByCompanyId(anyString())).thenReturn(Optional.of(CompanyTaxProfile.builder()
                .companyId(company.getValue().toString()).regime(TaxRegime.REGIME_14D3_PROPYME_GENERAL)
                .ppmRate(null).build()));
        TaxAdjustmentRepositoryPort adj = mock(TaxAdjustmentRepositoryPort.class);
        when(adj.findByCompanyIdAndFiscalYear(anyString(), anyInt())).thenReturn(List.of());
        LegalParameterProvider lp = mock(LegalParameterProvider.class);
        when(lp.require(anyString(), any())).thenReturn(new BigDecimal("0.125"));
        return new F22DraftService(profiles, new RLICalculatorService(adj), new IDPCCalculatorService(lp),
                new BalanceSheetService(repo, accounts), mock(F29CalculatorService.class));
    }

    private static BigDecimal b(long v) {
        return BigDecimal.valueOf(v);
    }

    /**
     * TRB-08 (P0). AC 2026, Pro Pyme 14 D N°3 (12,5 %). Ingresos 10.000.000, gastos 6.000.000,
     * con el cierre del período registrado (asiento CLOSING a 3302). Resultado esperado
     * 4.000.000; IDPC = 4.000.000 × 12,5 % = 500.000. Hoy el F22 lee la clave
     * "UTILIDAD DEL EJERCICIO" y la cuenta 3302 se llama "Utilidad del Ejercicio": 0 e IDPC 0.
     */
    @Test
    void TRB08_f22TrasCierreMensualNoPierdeElResultado() {
        List<AccountingEntry> e = List.of(
                asiento(LocalDate.of(2026, 3, 1), EntryType.SALE,
                        AccountingEntryLine.debit("110101", "Caja", b(10_000_000)),
                        AccountingEntryLine.credit("410101", "Ventas", b(10_000_000))),
                asiento(LocalDate.of(2026, 3, 2), EntryType.PURCHASE,
                        AccountingEntryLine.debit("510101", "Gasto", b(6_000_000)),
                        AccountingEntryLine.credit("110101", "Caja", b(6_000_000))),
                asiento(LocalDate.of(2026, 3, 31), EntryType.CLOSING,
                        AccountingEntryLine.debit("410101", "Cierre", b(10_000_000)),
                        AccountingEntryLine.credit("510101", "Cierre", b(6_000_000)),
                        AccountingEntryLine.credit("3302", "Utilidad", b(4_000_000))));
        AnnualCloseResponse r = f22(e).calculateAnnualTaxes(2026, company.getValue().toString());
        assertThat(r.getFinancialResult()).isEqualByComparingTo("4000000");
        assertThat(r.getCalculatedTax()).isEqualByComparingTo("500000");
    }

    /**
     * TRB-09 (P0). El resultado del F22 debe ser solo del año comercial. AC 2025 ganó
     * 3.000.000 (sin cerrar), AC 2026 gana 4.000.000. Esperado F22 2026: 4.000.000.
     * Hoy el balance suma todos los asientos hasta el 31-12-2026: 7.000.000.
     */
    @Test
    void TRB09_f22SoloConsideraElAnoComercial() {
        List<AccountingEntry> e = List.of(
                asiento(LocalDate.of(2025, 6, 1), EntryType.SALE,
                        AccountingEntryLine.debit("110101", "Caja", b(3_000_000)),
                        AccountingEntryLine.credit("410101", "Ventas", b(3_000_000))),
                asiento(LocalDate.of(2026, 6, 1), EntryType.SALE,
                        AccountingEntryLine.debit("110101", "Caja", b(4_000_000)),
                        AccountingEntryLine.credit("410101", "Ventas", b(4_000_000))));
        AnnualCloseResponse r = f22(e).calculateAnnualTaxes(2026, company.getValue().toString());
        assertThat(r.getFinancialResult()).isEqualByComparingTo("4000000");
    }
}
