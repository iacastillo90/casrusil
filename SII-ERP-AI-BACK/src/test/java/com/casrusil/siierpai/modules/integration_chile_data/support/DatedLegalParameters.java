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

    private final Map<String, TreeMap<LocalDate, BigDecimal>> values = new HashMap<>();

    public DatedLegalParameters put(String code, String validFrom, String value) {
        values.computeIfAbsent(code, c -> new TreeMap<>()).put(LocalDate.parse(validFrom), new BigDecimal(value));
        return this;
    }

    /** Mismas filas de IDPC y retención de honorarios que siembran V9 y V14. */
    public static DatedLegalParameters taxRatesAsSeeded() {
        return new DatedLegalParameters()
                .put("IDPC_RATE_GENERAL", "2020-01-01", "0.27")
                .put("IDPC_RATE_PROPYME", "2020-01-01", "0.10")
                .put("IDPC_RATE_PROPYME", "2024-01-01", "0.125")
                .put("IDPC_RATE_PROPYME", "2028-01-01", "0.15")
                .put("FEES_RETENTION_RATE", "2024-01-01", "0.1375")
                .put("FEES_RETENTION_RATE", "2025-01-01", "0.145")
                .put("FEES_RETENTION_RATE", "2026-01-01", "0.1525")
                .put("FEES_RETENTION_RATE", "2027-01-01", "0.16")
                .put("FEES_RETENTION_RATE", "2028-01-01", "0.17");
    }

    @Override
    public Optional<BigDecimal> find(String code, LocalDate date) {
        TreeMap<LocalDate, BigDecimal> byDate = values.get(code);
        if (byDate == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(byDate.floorEntry(date)).map(Map.Entry::getValue);
    }

    @Override
    public List<IncomeTaxBracket> incomeTaxBrackets(LocalDate date) {
        throw new LegalParameterMissingException("INCOME_TAX_BRACKETS", date);
    }
}
