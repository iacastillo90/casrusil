package com.casrusil.siierpai.modules.compliance.application.service;

import com.casrusil.siierpai.modules.compliance.domain.model.CompanyTaxSettings;
import com.casrusil.siierpai.modules.compliance.domain.model.TaxRegime;
import com.casrusil.siierpai.modules.compliance.infrastructure.persistence.entity.CompanyTaxSettingsEntity;
import com.casrusil.siierpai.modules.compliance.infrastructure.persistence.repository.CompanyTaxSettingsJpaRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;

/**
 * Régimen tributario y tasa de PPM por empresa. Mientras el contador no los confirme, el F29 usa
 * Pro Pyme General con la tasa legal de PPM de cada mes (0,125 % entre agosto 2025 y diciembre 2027,
 * Circular SII 53/2025). Una tasa nula significa "usar la tasa legal".
 */
@Service
public class CompanyTaxSettingsService {

    /** Tope de sanidad: ninguna tasa de PPM de primera categoría llega a 10 %. */
    private static final BigDecimal MAX_PPM_RATE = BigDecimal.TEN;

    private final CompanyTaxSettingsJpaRepository repository;

    public CompanyTaxSettingsService(CompanyTaxSettingsJpaRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public CompanyTaxSettings get(CompanyId companyId) {
        return repository.findById(companyId.value())
                .map(e -> new CompanyTaxSettings(TaxRegime.valueOf(e.getTaxRegime()), e.getPpmRate(), true))
                .orElseGet(CompanyTaxSettings::defaults);
    }

    @Transactional
    public CompanyTaxSettings update(CompanyId companyId, String regime, BigDecimal ppmRate) {
        TaxRegime parsed;
        try {
            parsed = TaxRegime.valueOf(regime == null ? "" : regime.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(
                    "Régimen inválido: use PRO_PYME_GENERAL, PRO_PYME_TRANSPARENTE o GENERAL_14A.");
        }
        if (ppmRate != null && (ppmRate.signum() < 0 || ppmRate.compareTo(MAX_PPM_RATE) >= 0)) {
            throw new IllegalArgumentException("La tasa de PPM debe estar entre 0 % y 10 %, o vacía para usar la tasa legal.");
        }
        BigDecimal rate = ppmRate == null ? null : ppmRate.setScale(3, RoundingMode.HALF_UP);
        repository.save(new CompanyTaxSettingsEntity(companyId.value(), parsed.name(), rate, Instant.now()));
        return new CompanyTaxSettings(parsed, rate, true);
    }
}
