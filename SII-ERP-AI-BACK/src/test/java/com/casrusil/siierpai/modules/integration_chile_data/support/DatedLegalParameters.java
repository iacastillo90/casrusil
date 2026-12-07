package com.casrusil.siierpai.modules.integration_chile_data.support;

import com.casrusil.siierpai.modules.integration_chile_data.domain.exception.LegalParameterMissingException;
import com.casrusil.siierpai.modules.integration_chile_data.domain.model.IncomeTaxBracket;
import com.casrusil.siierpai.modules.integration_chile_data.domain.port.out.LegalParameterProvider;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Parámetros legales en memoria con vigencia: como {@code legal_parameters},
 * devuelve el último valor con {@code valid_from <= fecha}.
 */
public class DatedLegalParameters implements LegalParameterProvider {

    private record Row(BigDecimal value, LocalDate validTo) {
    }

    private final Map<String, TreeMap<LocalDate, Row>> values = new HashMap<>();

    public DatedLegalParameters put(String code, String validFrom, String value) {
        return put(code, validFrom, value, null);
    }

    /** Con fin de vigencia ({@code valid_to}, V14); {@code null} = sin fin. */
    public DatedLegalParameters put(String code, String validFrom, String value, String validTo) {
        values.computeIfAbsent(code, c -> new TreeMap<>()).put(LocalDate.parse(validFrom),
                new Row(new BigDecimal(value), validTo == null ? null : LocalDate.parse(validTo)));
        return this;
    }

    /** Mismas filas de IDPC y retención de honorarios que siembran V9 y V14. */
    public static DatedLegalParameters taxRatesAsSeeded() {
        return new DatedLegalParameters()
                .put("IDPC_RATE_GENERAL", "2020-01-01", "0.27")
                .put("IDPC_RATE_PROPYME", "2020-01-01", "0.10")
                .put("IDPC_RATE_PROPYME", "2024-01-01", "0.125")
                .put("IDPC_RATE_PROPYME", "2028-01-01", "0.15", "2028-12-31")
                .put("FEES_RETENTION_RATE", "2020-01-01", "0.1075")
                .put("FEES_RETENTION_RATE", "2021-01-01", "0.115")
                .put("FEES_RETENTION_RATE", "2022-01-01", "0.1225")
                .put("FEES_RETENTION_RATE", "2023-01-01", "0.13")
                .put("FEES_RETENTION_RATE", "2024-01-01", "0.1375")
                .put("FEES_RETENTION_RATE", "2025-01-01", "0.145")
                .put("FEES_RETENTION_RATE", "2026-01-01", "0.1525")
                .put("FEES_RETENTION_RATE", "2027-01-01", "0.16")
                .put("FEES_RETENTION_RATE", "2028-01-01", "0.17");
    }

    @Override
    public Optional<BigDecimal> find(String code, LocalDate date) {
        TreeMap<LocalDate, Row> byDate = values.get(code);
        if (byDate == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(byDate.floorEntry(date))
                .map(Map.Entry::getValue)
                .filter(row -> row.validTo() == null || !date.isAfter(row.validTo()))
                .map(Row::value);
    }

    @Override
    public List<IncomeTaxBracket> incomeTaxBrackets(LocalDate date) {
        throw new LegalParameterMissingException("INCOME_TAX_BRACKETS", date);
    }
}
