package com.casrusil.siierpai.modules.financial_shield.domain.service;

import com.casrusil.siierpai.modules.financial_shield.domain.model.GreenScore;
import com.casrusil.siierpai.modules.sustainability.infrastructure.persistence.repository.SustainabilityRecordRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** D11: el puntaje verde no inventa puntaje ni beneficios. */
class GreenCreditScoringServiceTest {

    private final SustainabilityRecordRepository repository = mock(SustainabilityRecordRepository.class);
    private final GreenCreditScoringService service = new GreenCreditScoringService(repository);

    @Test
    void sinHuella_sinDatos() {
        CompanyId company = CompanyId.random();
        when(repository.sumCarbonFootprintBetween(eq(company.getValue()), any(), any())).thenReturn(null);

        GreenScore score = service.calculateScore(company);

        assertEquals(GreenCreditScoringService.SIN_DATOS, score.level());
        assertTrue(score.benefits().isEmpty());
    }

    @Test
    void conHuellaBaja_sinParametros_noDaBeneficiosNiCreditoVerde() {
        CompanyId company = CompanyId.random();
        when(repository.sumCarbonFootprintBetween(eq(company.getValue()), any(), any()))
                .thenReturn(new BigDecimal("100"));

        GreenScore score = service.calculateScore(company);

        assertEquals(GreenCreditScoringService.SIN_PARAMETROS, score.level());
        assertEquals(0, new BigDecimal("100").compareTo(score.carbonFootprintKg()));
        assertTrue(score.benefits().isEmpty());
        assertFalse(score.isEligibleForGreenCredit());
    }
}
