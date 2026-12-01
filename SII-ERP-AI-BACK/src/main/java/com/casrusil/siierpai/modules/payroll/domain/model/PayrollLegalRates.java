package com.casrusil.siierpai.modules.payroll.domain.model;

import com.casrusil.siierpai.modules.integration_chile_data.domain.model.IncomeTaxBracket;
import com.casrusil.siierpai.modules.integration_chile_data.domain.model.LegalParameterCode;
import com.casrusil.siierpai.modules.integration_chile_data.domain.port.out.LegalParameterProvider;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Function;

/**
 * Valores legales vigentes para un período de remuneraciones. Se arma desde
 * {@code legal_parameters}; ninguna tasa queda fija en el código.
 *
 * @param afpWorkerRate tasa AFP (cargo trabajador) por nombre de AFP; lanza 422 si falta
 */
public record PayrollLegalRates(
        LocalDate date,
        Function<String, BigDecimal> afpWorkerRate,
        BigDecimal afpEmployerIndividualRate,
        BigDecimal sisEmployerRate,
        BigDecimal lifeExpectancyEmployerRate,
        BigDecimal protectedReturnEmployerRate,
        BigDecimal healthRate,
        BigDecimal afcWorkerRateIndefinite,
        BigDecimal afcEmployerRateIndefinite,
        BigDecimal afcEmployerRateFixedTerm,
        BigDecimal afcEmployerRateIndefinite11y,
        BigDecimal afcEmployerRateHousehold,
        BigDecimal taxableCapAfpUf,
        BigDecimal taxableCapAfcUf,
        BigDecimal minimumWage,
        BigDecimal gratificationRate,
        BigDecimal gratificationCapImmYear,
        BigDecimal weeklyHoursMax,
        BigDecimal overtimeSurcharge,
        BigDecimal familyAllowanceALimit, BigDecimal familyAllowanceAAmount,
        BigDecimal familyAllowanceBLimit, BigDecimal familyAllowanceBAmount,
        BigDecimal familyAllowanceCLimit, BigDecimal familyAllowanceCAmount,
        List<IncomeTaxBracket> incomeTaxBrackets) {

    /** Valores vigentes al primer día del período. */
    public static PayrollLegalRates load(LegalParameterProvider p, LocalDate date) {
        return new PayrollLegalRates(
                date,
                afp -> p.require(LegalParameterCode.afpWorkerRate(afp), date),
                p.require(LegalParameterCode.AFP_EMPLOYER_INDIVIDUAL_RATE, date),
                p.require(LegalParameterCode.SIS_EMPLOYER_RATE, date),
                p.require(LegalParameterCode.LIFE_EXPECTANCY_EMPLOYER_RATE, date),
                p.require(LegalParameterCode.PROTECTED_RETURN_EMPLOYER_RATE, date),
                p.require(LegalParameterCode.HEALTH_RATE, date),
                p.require(LegalParameterCode.AFC_WORKER_RATE_INDEFINITE, date),
                p.require(LegalParameterCode.AFC_EMPLOYER_RATE_INDEFINITE, date),
                p.require(LegalParameterCode.AFC_EMPLOYER_RATE_FIXED_TERM, date),
                p.require(LegalParameterCode.AFC_EMPLOYER_RATE_INDEFINITE_11Y, date),
                p.require(LegalParameterCode.AFC_EMPLOYER_RATE_HOUSEHOLD, date),
                p.require(LegalParameterCode.TAXABLE_CAP_AFP_UF, date),
                p.require(LegalParameterCode.TAXABLE_CAP_AFC_UF, date),
                p.require(LegalParameterCode.MINIMUM_WAGE, date),
                p.require(LegalParameterCode.GRATIFICATION_RATE, date),
                p.require(LegalParameterCode.GRATIFICATION_CAP_IMM_YEAR, date),
                p.require(LegalParameterCode.WEEKLY_HOURS_MAX, date),
                p.require(LegalParameterCode.OVERTIME_SURCHARGE, date),
                p.require(LegalParameterCode.FAMILY_ALLOWANCE_A_LIMIT, date),
                p.require(LegalParameterCode.FAMILY_ALLOWANCE_A_AMOUNT, date),
                p.require(LegalParameterCode.FAMILY_ALLOWANCE_B_LIMIT, date),
                p.require(LegalParameterCode.FAMILY_ALLOWANCE_B_AMOUNT, date),
                p.require(LegalParameterCode.FAMILY_ALLOWANCE_C_LIMIT, date),
                p.require(LegalParameterCode.FAMILY_ALLOWANCE_C_AMOUNT, date),
                p.incomeTaxBrackets(date));
    }
}
