package com.casrusil.siierpai.modules.accounting.domain.service;

import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.model.EntryType;
import com.casrusil.siierpai.modules.accounting.domain.model.F29Report;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.compliance.infrastructure.persistence.repository.TaxParameterJpaRepository;
import com.casrusil.siierpai.modules.fees.domain.model.FeeReceipt;
import com.casrusil.siierpai.modules.fees.domain.port.out.FeeReceiptRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class F29CalculatorServiceTest {

    private static final YearMonth PERIOD = YearMonth.of(2025, 10);
    private final CompanyId companyId = CompanyId.random();

    @InjectMocks
    private F29CalculatorService f29CalculatorService;

    @Mock
    private AccountingEntryRepository accountingEntryRepository;
    @Mock
    private FeeReceiptRepository feeReceiptRepository;
    @Mock
    private AnomalyDetectionService anomalyDetectionService;
    @Mock
    private TaxParameterJpaRepository taxParameterRepository;
    @Mock
    private com.casrusil.siierpai.modules.compliance.application.service.CompanyTaxSettingsService taxSettingsService;

    @BeforeEach
    void setUp() {
        when(taxParameterRepository.findById(anyString())).thenReturn(Optional.empty());
        when(taxSettingsService.get(any()))
                .thenReturn(com.casrusil.siierpai.modules.compliance.domain.model.CompanyTaxSettings.defaults());
        when(feeReceiptRepository.findByCompanyIdAndIssueDateBetween(any(), any(), any()))
                .thenReturn(Collections.emptyList());
    }

    private AccountingEntry entry(LocalDate date, EntryType type, AccountingEntryLine... lines) {
        return new AccountingEntry(companyId, date, "test", "ref", "INVOICE", "76123456-7", "Cliente",
                "33", "1", "POSTED", List.of(lines), type);
    }

    private static AccountingEntryLine d(String code, String amount) {
        return AccountingEntryLine.debit(code, code, new BigDecimal(amount));
    }

    private static AccountingEntryLine c(String code, String amount) {
        return AccountingEntryLine.credit(code, code, new BigDecimal(amount));
    }

    private void givenEntries(AccountingEntry... entries) {
        when(accountingEntryRepository.findByCompanyIdAndEntryDateBetween(companyId, PERIOD.atDay(1),
                PERIOD.atEndOfMonth())).thenReturn(List.of(entries));
    }

    @Test
    void ppmLegalProPymeDeCeroCientoVeinticincoSobreIngresosBrutosNetosDeNotasDeCredito() {
        AccountingEntry venta = entry(PERIOD.atDay(5), EntryType.SALE,
                d("110501", "1190000"), c("210401", "190000"), c("410101", "1000000"));
        AccountingEntry notaCredito = entry(PERIOD.atDay(9), EntryType.SALE,
                c("110501", "119000"), d("210401", "19000"), d("410101", "100000"));
        givenEntries(venta, notaCredito);

        F29Report report = f29CalculatorService.calculateF29(companyId, PERIOD);

        assertEquals(new BigDecimal("900000"), report.ppmBase());
        assertEquals(0, new BigDecimal("0.125").compareTo(report.ppmRate()));
        assertEquals(new BigDecimal("1125"), report.ppmAmount());
        // IVA 171.000 + PPM 1.125 (0,125 %: Ley 21.755, Circular SII 53/2025)
        assertEquals(new BigDecimal("172125"), report.totalPayable());
        assertTrue(report.details().stream().anyMatch(l -> l.code().equals("62")));
    }

    @Test
    void desde2028LaTasaLegalProPymeVuelveACeroVeinticinco() {
        YearMonth enero2028 = YearMonth.of(2028, 1);
        when(accountingEntryRepository.findByCompanyIdAndEntryDateBetween(companyId, enero2028.atDay(1),
                enero2028.atEndOfMonth())).thenReturn(List.of(entry(enero2028.atDay(5), EntryType.SALE,
                        d("110501", "1190000"), c("210401", "190000"), c("410101", "1000000"))));

        F29Report report = f29CalculatorService.calculateF29(companyId, enero2028);

        assertEquals(0, new BigDecimal("0.25").compareTo(report.ppmRate()));
        assertEquals(new BigDecimal("2500"), report.ppmAmount());
    }

    @Test
    void laTasaQueFijaElContadorReemplazaALaLegal() {
        when(taxSettingsService.get(any())).thenReturn(new com.casrusil.siierpai.modules.compliance.domain.model
                .CompanyTaxSettings(com.casrusil.siierpai.modules.compliance.domain.model.TaxRegime.PRO_PYME_GENERAL,
                        new BigDecimal("0.25"), true));
        givenEntries(entry(PERIOD.atDay(5), EntryType.SALE,
                d("110501", "1190000"), c("210401", "190000"), c("410101", "1000000")));

        F29Report report = f29CalculatorService.calculateF29(companyId, PERIOD);

        assertEquals(new BigDecimal("2500"), report.ppmAmount());
    }

    @Test
    void conTasaDePpmCeroNoSePaga() {
        when(taxSettingsService.get(any())).thenReturn(new com.casrusil.siierpai.modules.compliance.domain.model
                .CompanyTaxSettings(com.casrusil.siierpai.modules.compliance.domain.model.TaxRegime.GENERAL_14A,
                        BigDecimal.ZERO, true));
        givenEntries(entry(PERIOD.atDay(5), EntryType.SALE,
                d("110501", "1190"), c("210401", "190"), c("410101", "1000")));

        F29Report report = f29CalculatorService.calculateF29(companyId, PERIOD);

        assertEquals(0, report.ppmAmount().signum());
        assertEquals(new BigDecimal("190"), report.totalPayable());
    }

    @Test
    void sinAsientosDevuelveCeros() {
        givenEntries();

        F29Report report = f29CalculatorService.calculateF29(companyId, PERIOD);

        assertEquals(0, report.vatDebit().signum());
        assertEquals(0, report.vatCredit().signum());
        assertEquals(0, report.vatPayable().signum());
        assertEquals(0, report.totalSalesTaxable().signum());
        assertEquals(0, report.totalSalesExempt().signum());
    }

    @Test
    void ventaMenosCompraDaIvaAPagar() {
        AccountingEntry venta = entry(PERIOD.atDay(5), EntryType.SALE,
                d("110501", "1190"), c("210401", "190"), c("410101", "1000"));
        AccountingEntry compra = entry(PERIOD.atDay(6), EntryType.PURCHASE,
                c("210101", "595"), d("110801", "95"), d("510101", "500"));
        givenEntries(venta, compra);

        F29Report report = f29CalculatorService.calculateF29(companyId, PERIOD);

        assertEquals(new BigDecimal("190"), report.vatDebit());
        assertEquals(new BigDecimal("95"), report.vatCredit());
        assertEquals(new BigDecimal("95"), report.vatPayable());
        assertEquals(0, report.vatRecoverable().signum());
        assertEquals(new BigDecimal("1000"), report.totalSalesTaxable());
        assertEquals(new BigDecimal("500"), report.totalPurchasesTaxable());
        assertEquals(2, report.evidenceIds().size());
    }

    @Test
    void notaDeCreditoDeVentaRebajaElDebito() {
        AccountingEntry venta = entry(PERIOD.atDay(5), EntryType.SALE,
                d("110501", "1190"), c("210401", "190"), c("410101", "1000"));
        AccountingEntry notaCredito = entry(PERIOD.atDay(9), EntryType.SALE,
                c("110501", "119"), d("210401", "19"), d("410101", "100"));
        givenEntries(venta, notaCredito);

        F29Report report = f29CalculatorService.calculateF29(companyId, PERIOD);

        assertEquals(new BigDecimal("171"), report.vatDebit());
        assertEquals(new BigDecimal("900"), report.totalSalesTaxable());
    }

    @Test
    void masCreditoQueDebitoDejaRemanente() {
        AccountingEntry compra = entry(PERIOD.atDay(6), EntryType.PURCHASE,
                c("210101", "1190"), d("110801", "190"), d("510101", "1000"));
        givenEntries(compra);

        F29Report report = f29CalculatorService.calculateF29(companyId, PERIOD);

        assertEquals(0, report.vatPayable().signum());
        assertEquals(new BigDecimal("190"), report.vatRecoverable());
        assertTrue(report.details().stream().anyMatch(l -> l.code().equals("077")));
    }

    @Test
    void sumaRetencionesDeHonorariosAlTotal() {
        givenEntries(entry(PERIOD.atDay(5), EntryType.SALE,
                d("110501", "1190"), c("210401", "190"), c("410101", "1000")));
        FeeReceipt boleta = FeeReceipt.create(companyId, 10L, "11111111-1", "76123456-7", "Profesional",
                PERIOD.atDay(3), new BigDecimal("100000"), new BigDecimal("13750"), new BigDecimal("86250"));
        when(feeReceiptRepository.findByCompanyIdAndIssueDateBetween(companyId, PERIOD.atDay(1),
                PERIOD.atEndOfMonth())).thenReturn(List.of(boleta));

        F29Report report = f29CalculatorService.calculateF29(companyId, PERIOD);

        assertEquals(new BigDecimal("13750"), report.feeWithholding());
        // IVA 190 + honorarios 13.750 + PPM 1 (0,125 % de 1.000, redondeado al peso)
        assertEquals(new BigDecimal("13941"), report.totalPayable());
    }

    @Test
    void elImpuestoUnicoDeLaNominaVaEnElCodigo48YSumaAlTotal() {
        AccountingEntry nomina = new AccountingEntry(companyId, PERIOD.atEndOfMonth(), "Centralización", "7",
                "PAYROLL", null, null, "REMUNERACIONES", "7", "POSTED", List.of(
                        d("520101", "1000000"),
                        c("210701", "800000"),
                        c("210702", "150000"),
                        c("210501", "50000")),
                EntryType.NORMAL);
        AccountingEntry venta = entry(PERIOD.atDay(10), EntryType.NORMAL,
                d("110201", "119000"), c("410101", "100000"), c("210401", "19000"));
        givenEntries(nomina, venta);

        F29Report report = f29CalculatorService.calculateF29(companyId, PERIOD);

        assertEquals(0, new BigDecimal("50000").compareTo(report.payrollTaxWithholding()));
        assertTrue(report.details().stream()
                .anyMatch(l -> l.code().equals("48") && l.amount().compareTo(new BigDecimal("50000")) == 0));
        // Las remuneraciones no son compras afectas.
        assertEquals(0, BigDecimal.ZERO.compareTo(report.totalPurchasesTaxable()));
        // IVA + impuesto único 50.000 + PPM 125 (0,125 % de 100.000)
        assertEquals(0, report.vatPayable().add(new BigDecimal("50125")).compareTo(report.totalPayable()));
    }
}
