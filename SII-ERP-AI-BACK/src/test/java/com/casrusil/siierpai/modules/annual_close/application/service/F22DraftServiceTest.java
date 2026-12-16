package com.casrusil.siierpai.modules.annual_close.application.service;

import com.casrusil.siierpai.modules.accounting.domain.model.BalanceSheetReport;
import com.casrusil.siierpai.modules.accounting.domain.model.F29Report;
import com.casrusil.siierpai.modules.accounting.domain.service.BalanceSheetService;
import com.casrusil.siierpai.modules.accounting.domain.service.F29CalculatorService;
import com.casrusil.siierpai.modules.annual_close.domain.dto.AnnualCloseResponse;
import com.casrusil.siierpai.modules.compliance.application.service.CompanyTaxSettingsService;
import com.casrusil.siierpai.modules.compliance.domain.model.CompanyTaxSettings;
import com.casrusil.siierpai.modules.compliance.domain.model.TaxRegime;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class F22DraftServiceTest {

    private final CompanyTaxSettingsService taxSettings = mock(CompanyTaxSettingsService.class);
    private final RLICalculatorService rli = mock(RLICalculatorService.class);
    private final BalanceSheetService balance = mock(BalanceSheetService.class);
    private final F29CalculatorService f29 = mock(F29CalculatorService.class);
    private final F22DraftService service = new F22DraftService(taxSettings, rli, new IDPCCalculatorService(),
            balance, f29);
    private final String companyId = UUID.randomUUID().toString();

    private static void assertAmount(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual), () -> "esperado " + expected + " y fue " + actual);
    }

    private static F29Report f29WithPpm(YearMonth period, String ppm) {
        BigDecimal z = BigDecimal.ZERO;
        return new F29Report(period, z, z, z, z, z, z, z, z, z, new BigDecimal(ppm), List.of(), List.of(), z, z,
                z, new BigDecimal(ppm));
    }

    @Test
    void proPymeGeneral2026PagaDoceComaCincoPorCientoMenosLosPpmDelAno() {
        when(taxSettings.get(any())).thenReturn(CompanyTaxSettings.defaults());
        when(balance.generateBalanceSheet(any(CompanyId.class), any(LocalDate.class))).thenReturn(new BalanceSheetReport(
                LocalDate.of(2026, 12, 31), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, Map.of(), Map.of(),
                Map.of("UTILIDAD DEL EJERCICIO", new BigDecimal("10000000")), true, List.of()));
        when(rli.calculateRLI(any(), anyString(), anyInt())).thenReturn(new BigDecimal("10000000"));
        when(rli.calculateTotalAdditions(anyString(), anyInt())).thenReturn(BigDecimal.ZERO);
        when(rli.calculateTotalDeductions(anyString(), anyInt())).thenReturn(BigDecimal.ZERO);
        when(f29.calculateF29(any(), any())).thenAnswer(inv -> f29WithPpm(inv.getArgument(1), "1000"));

        AnnualCloseResponse response = service.calculateAnnualTaxes(2026, companyId);

        assertAmount("1250000", response.getCalculatedTax());
        assertAmount("12000", response.getTotalPPM());
        assertAmount("1238000", response.getTaxToPayOrReturn());
    }

    @Test
    void tasasDeIdpcPorRegimenYAno() {
        IDPCCalculatorService idpc = new IDPCCalculatorService();
        assertAmount("0.125", idpc.rateFor(TaxRegime.PRO_PYME_GENERAL, 2025));
        assertAmount("0.125", idpc.rateFor(TaxRegime.PRO_PYME_GENERAL, 2027));
        assertAmount("0.15", idpc.rateFor(TaxRegime.PRO_PYME_GENERAL, 2028));
        assertAmount("0.25", idpc.rateFor(TaxRegime.PRO_PYME_GENERAL, 2029));
        assertAmount("0.27", idpc.rateFor(TaxRegime.GENERAL_14A, 2026));
        assertAmount("0", idpc.rateFor(TaxRegime.PRO_PYME_TRANSPARENTE, 2026));
        assertAmount("0", idpc.calculateIDPC(new BigDecimal("-500"), TaxRegime.GENERAL_14A, 2026));
    }
}
