package com.casrusil.siierpai.modules.annual_close.application.service;

import com.casrusil.siierpai.modules.annual_close.domain.dto.AnnualCloseResponse;
import com.casrusil.siierpai.modules.compliance.application.service.CompanyTaxSettingsService;
import com.casrusil.siierpai.modules.compliance.domain.model.CompanyTaxSettings;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import com.casrusil.siierpai.modules.accounting.domain.service.BalanceSheetService;
import com.casrusil.siierpai.modules.accounting.domain.service.F29CalculatorService;
import com.casrusil.siierpai.modules.accounting.domain.model.BalanceSheetReport;
import com.casrusil.siierpai.modules.accounting.domain.model.F29Report;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;

@Service
@RequiredArgsConstructor
public class F22DraftService implements AnnualCloseUseCase {

    private final CompanyTaxSettingsService taxSettingsService;
    private final RLICalculatorService rliCalculatorService;
    private final IDPCCalculatorService idpcCalculatorService;
    private final BalanceSheetService balanceSheetService;
    private final F29CalculatorService f29CalculatorService;

    @Override
    public AnnualCloseResponse calculateAnnualTaxes(int fiscalYear, String companyId) {
        // Mismo régimen con que se calcula el F29 (Pro Pyme General si el contador no lo ha fijado).
        CompanyTaxSettings settings = taxSettingsService.get(CompanyId.fromString(companyId));
                
        // Real financial result from BalanceSheetService
        BalanceSheetReport balanceSheet = balanceSheetService.generateBalanceSheet(
                CompanyId.fromString(companyId), 
                LocalDate.of(fiscalYear, 12, 31)
        );
        
        BigDecimal util = balanceSheet.equityAccounts().getOrDefault("UTILIDAD DEL EJERCICIO", BigDecimal.ZERO);
        BigDecimal perdida = balanceSheet.equityAccounts().getOrDefault("PÉRDIDA DEL EJERCICIO", BigDecimal.ZERO);
        // Resultado financiero real del ejercicio (utilidad - pérdida). Sin fallback ficticio:
        // si no hay datos, el resultado es 0 y así se refleja.
        BigDecimal financialResult = util.add(perdida);

        BigDecimal totalAdditions = rliCalculatorService.calculateTotalAdditions(companyId, fiscalYear);
        BigDecimal totalDeductions = rliCalculatorService.calculateTotalDeductions(companyId, fiscalYear);

        BigDecimal rli = rliCalculatorService.calculateRLI(financialResult, companyId, fiscalYear);

        BigDecimal idpc = idpcCalculatorService.calculateIDPC(rli, settings.regime(), fiscalYear);

        // PPM del año: suma del código 62 de los F29 de los 12 meses, con la tasa que rigió cada mes.
        // Se imputa en el F22 (código 36).
        BigDecimal ppmTotal = calculateAnnualPPM(companyId, fiscalYear);

        BigDecimal taxToPayOrReturn = idpc.subtract(ppmTotal);
        
        return AnnualCloseResponse.builder()
                .companyId(companyId)
                .fiscalYear(fiscalYear)
                .financialResult(financialResult)
                .totalAdditions(totalAdditions)
                .totalDeductions(totalDeductions)
                .rli(rli)
                .calculatedTax(idpc)
                .totalPPM(ppmTotal)
                .taxToPayOrReturn(taxToPayOrReturn)
                .build();
    }

    /** Suma del PPM determinado (código 62) en los F29 de enero a diciembre del ejercicio. */
    private BigDecimal calculateAnnualPPM(String companyId, int fiscalYear) {
        CompanyId cid = CompanyId.fromString(companyId);
        BigDecimal total = BigDecimal.ZERO;
        for (int month = 1; month <= 12; month++) {
            F29Report f29 = f29CalculatorService.calculateF29(cid, YearMonth.of(fiscalYear, month));
            if (f29 != null && f29.ppmAmount() != null) {
                total = total.add(f29.ppmAmount());
            }
        }
        return total;
    }
}
