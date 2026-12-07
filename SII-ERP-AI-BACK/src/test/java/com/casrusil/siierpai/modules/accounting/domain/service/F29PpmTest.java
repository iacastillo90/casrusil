package com.casrusil.siierpai.modules.accounting.domain.service;

import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.model.EntryType;
import com.casrusil.siierpai.modules.accounting.domain.model.F29Report;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.annual_close.domain.model.CompanyTaxProfile;
import com.casrusil.siierpai.modules.annual_close.domain.model.TaxRegime;
import com.casrusil.siierpai.modules.annual_close.domain.port.CompanyTaxProfileRepositoryPort;
import com.casrusil.siierpai.modules.fees.domain.port.out.FeeReceiptRepository;
import com.casrusil.siierpai.modules.integration_chile_data.domain.port.out.LegalParameterProvider;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** B23: PPM (código 062) en el F29 desde el perfil tributario. */
class F29PpmTest {

    private final AccountingEntryRepository entries = mock(AccountingEntryRepository.class);
    private final FeeReceiptRepository fees = mock(FeeReceiptRepository.class);
    private final CompanyTaxProfileRepositoryPort profiles = mock(CompanyTaxProfileRepositoryPort.class);
    private final F29CalculatorService service = new F29CalculatorService(entries, fees,
            mock(AnomalyDetectionService.class), mock(LegalParameterProvider.class), profiles);

    private final CompanyId company = CompanyId.random();
    private final YearMonth period = YearMonth.of(2026, 12);

    @Test
    void ppmSobreIngresosBrutosAfectosYExentos() {
        when(entries.findByCompanyIdAndEntryDateBetween(any(), any(), any())).thenReturn(List.of(
                sale("410101", 8_930_000, 1_696_700),
                sale("410102", 70_000, 0)));
        when(fees.findByCompanyIdAndIssueDateBetween(any(), any(), any())).thenReturn(List.of());
        when(profiles.findByCompanyId(company.getValue().toString())).thenReturn(Optional.of(profile("0.0025")));

        F29Report f29 = service.calculateF29(company, period);

        // 0,25% × (8.930.000 + 70.000) = 22.500
        assertThat(f29.ppmAmount()).isEqualByComparingTo("22500");
        assertThat(f29.details()).anyMatch(l -> l.code().equals("062") && l.description().contains("0.25%"));
        assertThat(f29.totalPayable()).isEqualByComparingTo(new BigDecimal(1_696_700 + 22_500));
    }

    @Test
    void conRemanenteDeIvaElPpmIgualSePaga() {
        when(entries.findByCompanyIdAndEntryDateBetween(any(), any(), any())).thenReturn(List.of(
                sale("410101", 100_000, 19_000), purchase(500_000, 95_000)));
        when(fees.findByCompanyIdAndIssueDateBetween(any(), any(), any())).thenReturn(List.of());
        when(profiles.findByCompanyId(any())).thenReturn(Optional.of(profile("0.01")));

        F29Report f29 = service.calculateF29(company, period);

        assertThat(f29.vatRecoverable()).isEqualByComparingTo("76000");
        assertThat(f29.ppmAmount()).isEqualByComparingTo("1000");
        assertThat(f29.totalPayable()).isEqualByComparingTo("1000");
    }

    @Test
    void perfilSinTasa_sinPpmYConAdvertencia() {
        when(entries.findByCompanyIdAndEntryDateBetween(any(), any(), any()))
                .thenReturn(List.of(sale("410101", 100_000, 19_000)));
        when(fees.findByCompanyIdAndIssueDateBetween(any(), any(), any())).thenReturn(List.of());
        when(profiles.findByCompanyId(any())).thenReturn(Optional.of(profile(null)));

        F29Report f29 = service.calculateF29(company, period);

        assertThat(f29.ppmAmount()).isEqualByComparingTo("0");
        assertThat(f29.totalPayable()).isEqualByComparingTo("19000");
        assertThat(f29.warnings()).anyMatch(w -> w.contains("tasa PPM"));
    }

    private CompanyTaxProfile profile(String rate) {
        return CompanyTaxProfile.builder().companyId(company.getValue().toString())
                .regime(TaxRegime.REGIME_14D3_PROPYME_GENERAL)
                .ppmRate(rate == null ? null : new BigDecimal(rate)).build();
    }

    private AccountingEntry sale(String salesAccount, long net, long vat) {
        List<AccountingEntryLine> lines = new java.util.ArrayList<>();
        lines.add(AccountingEntryLine.debit("110501", "Clientes", BigDecimal.valueOf(net + vat)));
        lines.add(AccountingEntryLine.credit(salesAccount, "Ventas", BigDecimal.valueOf(net)));
        if (vat > 0) {
            lines.add(AccountingEntryLine.credit("210401", "IVA DF", BigDecimal.valueOf(vat)));
        }
        return new AccountingEntry(company, period.atDay(5), "Venta", "1", "INVOICE", "1-9", "Cliente", "33", "1",
                "POSTED", lines, EntryType.SALE);
    }

    private AccountingEntry purchase(long net, long vat) {
        return new AccountingEntry(company, period.atDay(6), "Compra", "2", "INVOICE", "2-7", "Proveedor", "33",
                "2", "POSTED", List.of(
                        AccountingEntryLine.debit("110399", "Existencias", BigDecimal.valueOf(net)),
                        AccountingEntryLine.debit("110801", "IVA CF", BigDecimal.valueOf(vat)),
                        AccountingEntryLine.credit("210101", "Proveedores", BigDecimal.valueOf(net + vat))),
                EntryType.PURCHASE);
    }
}
