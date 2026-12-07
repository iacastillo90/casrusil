package com.casrusil.siierpai.modules.integration_chile_data.infrastructure.adapter;

import com.casrusil.siierpai.modules.integration_chile_data.domain.exception.LegalParameterMissingException;
import com.casrusil.siierpai.modules.integration_chile_data.domain.model.IncomeTaxBracket;
import com.casrusil.siierpai.modules.integration_chile_data.domain.port.out.LegalParameterProvider;
import com.casrusil.siierpai.modules.integration_chile_data.infrastructure.persistence.IncomeTaxBracketJpaRepository;
import com.casrusil.siierpai.modules.integration_chile_data.infrastructure.persistence.LegalParameterEntity;
import com.casrusil.siierpai.modules.integration_chile_data.infrastructure.persistence.LegalParameterJpaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** Lee los parámetros legales vigentes desde {@code legal_parameters} e {@code income_tax_brackets}. */
@Component
@RequiredArgsConstructor
public class JpaLegalParameterAdapter implements LegalParameterProvider {

    private final LegalParameterJpaRepository parameterRepository;
    private final IncomeTaxBracketJpaRepository bracketRepository;

    @Override
    @Transactional(readOnly = true)
    public Optional<BigDecimal> find(String code, LocalDate date) {
        // El último valor con valid_from <= fecha; si la fuente fijó su fin
        // (valid_to) y la fecha lo pasa, no hay valor vigente.
        return parameterRepository.findFirstByCodeAndValidFromLessThanEqualOrderByValidFromDesc(code, date)
                .filter(p -> p.getValidTo() == null || !date.isAfter(p.getValidTo()))
                .map(LegalParameterEntity::getValue);
    }

    @Override
    @Transactional(readOnly = true)
    public List<IncomeTaxBracket> incomeTaxBrackets(LocalDate date) {
        LocalDate validFrom = bracketRepository.findLatestValidFrom(date)
                .orElseThrow(() -> new LegalParameterMissingException("INCOME_TAX_BRACKETS", date));
        return bracketRepository.findByValidFromOrderByLowerUtmAsc(validFrom).stream()
                .map(b -> new IncomeTaxBracket(b.getLowerUtm(), b.getUpperUtm(), b.getFactor(), b.getRebateUtm()))
                .toList();
    }
}
