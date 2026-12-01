package com.casrusil.siierpai.modules.payroll.support;

import com.casrusil.siierpai.modules.integration_chile_data.domain.exception.LegalParameterMissingException;
import com.casrusil.siierpai.modules.integration_chile_data.domain.model.IncomeTaxBracket;
import com.casrusil.siierpai.modules.integration_chile_data.domain.port.out.LegalParameterProvider;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Parámetros legales en memoria con los mismos valores que siembra la migración
 * (Previred nov-2026, Ley 21.830, SII 2026). Vigentes desde 2026-11-01.
 */
public class InMemoryLegalParameters implements LegalParameterProvider {

    public static final LocalDate FROM = LocalDate.of(2026, 11, 1);
    private final Map<String, BigDecimal> values = new HashMap<>();

    public InMemoryLegalParameters() {
        put("AFP_WORKER_RATE.CAPITAL", "0.1144");
        put("AFP_WORKER_RATE.CUPRUM", "0.1144");
        put("AFP_WORKER_RATE.HABITAT", "0.1127");
        put("AFP_WORKER_RATE.PLANVITAL", "0.1116");
        put("AFP_WORKER_RATE.PROVIDA", "0.1145");
        put("AFP_WORKER_RATE.MODELO", "0.1058");
        put("AFP_WORKER_RATE.UNO", "0.1046");
        put("AFP_EMPLOYER_INDIVIDUAL_RATE", "0.0010");
        put("SIS_EMPLOYER_RATE", "0.0179");
        put("SOCIAL_SECURITY_EMPLOYER_RATE", "0.0090");
        put("LIFE_EXPECTANCY_EMPLOYER_RATE", "0.0071");
        put("PROTECTED_RETURN_EMPLOYER_RATE", "0.0019");
        put("HEALTH_RATE", "0.07");
        put("AFC_WORKER_RATE_INDEFINITE", "0.006");
        put("AFC_EMPLOYER_RATE_INDEFINITE", "0.024");
        put("AFC_EMPLOYER_RATE_FIXED_TERM", "0.03");
        put("AFC_EMPLOYER_RATE_INDEFINITE_11Y", "0.008");
        put("AFC_EMPLOYER_RATE_HOUSEHOLD", "0.03");
        put("TAXABLE_CAP_AFP_UF", "90");
        put("TAXABLE_CAP_IPS_UF", "60");
        put("TAXABLE_CAP_AFC_UF", "135.2");
        put("SEVERANCE_CAP_UF", "90");
        put("MINIMUM_WAGE", "553553");
        put("GRATIFICATION_RATE", "0.25");
        put("GRATIFICATION_CAP_IMM_YEAR", "4.75");
        put("WEEKLY_HOURS_MAX", "42");
        put("OVERTIME_SURCHARGE", "0.5");
        put("FAMILY_ALLOWANCE_A_LIMIT", "649039");
        put("FAMILY_ALLOWANCE_A_AMOUNT", "22601");
        put("FAMILY_ALLOWANCE_B_LIMIT", "947990");
        put("FAMILY_ALLOWANCE_B_AMOUNT", "13870");
        put("FAMILY_ALLOWANCE_C_LIMIT", "1478539");
        put("FAMILY_ALLOWANCE_C_AMOUNT", "4382");
    }

    public InMemoryLegalParameters put(String code, String value) {
        values.put(code, new BigDecimal(value));
        return this;
    }

    public InMemoryLegalParameters remove(String code) {
        values.remove(code);
        return this;
    }

    @Override
    public Optional<BigDecimal> find(String code, LocalDate date) {
        return date.isBefore(FROM) ? Optional.empty() : Optional.ofNullable(values.get(code));
    }

    @Override
    public List<IncomeTaxBracket> incomeTaxBrackets(LocalDate date) {
        if (date.isBefore(LocalDate.of(2026, 1, 1))) {
            throw new LegalParameterMissingException("INCOME_TAX_BRACKETS", date);
        }
        return List.of(
                b("0", "13.5", "0", "0"), b("13.5", "30", "0.04", "0.54"), b("30", "50", "0.08", "1.74"),
                b("50", "70", "0.135", "4.49"), b("70", "90", "0.23", "11.14"), b("90", "120", "0.304", "17.80"),
                b("120", "310", "0.35", "23.32"), b("310", null, "0.40", "38.82"));
    }

    private static IncomeTaxBracket b(String lo, String hi, String f, String r) {
        return new IncomeTaxBracket(new BigDecimal(lo), hi == null ? null : new BigDecimal(hi), new BigDecimal(f), new BigDecimal(r));
    }
}
