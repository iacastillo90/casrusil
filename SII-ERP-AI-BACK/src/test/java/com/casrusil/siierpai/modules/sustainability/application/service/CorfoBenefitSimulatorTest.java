package com.casrusil.siierpai.modules.sustainability.application.service;

import com.casrusil.siierpai.modules.sustainability.infrastructure.adapter.in.rest.dto.GreenPassportDTO;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

/** D11 / B18: sin parámetros oficiales CORFO el simulador no estima beneficios. */
class CorfoBenefitSimulatorTest {

    @Test
    void sinParametrosOficiales_respondeSinDatosAunConSaludAmbientalAlta() {
        GreenPassportDTO passport = new GreenPassportDTO(new BigDecimal("90"), new BigDecimal("95"),
                new BigDecimal("10"), 5, "LOW");

        CorfoBenefitSimulator.CorfoBenefitSimulation result = new CorfoBenefitSimulator().simulate(passport);

        assertEquals(CorfoBenefitSimulator.SIN_DATOS, result.eligibilityStatus());
        assertFalse(result.dataAvailable());
        assertNull(result.taxRebatePercentage());
        assertNull(result.preferentialCreditRate());
        assertNull(result.nextLevelRequirement());
    }
}
