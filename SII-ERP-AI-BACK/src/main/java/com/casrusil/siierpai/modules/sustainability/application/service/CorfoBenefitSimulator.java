package com.casrusil.siierpai.modules.sustainability.application.service;

import com.casrusil.siierpai.modules.sustainability.infrastructure.adapter.in.rest.dto.GreenPassportDTO;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

/**
 * Simulador de beneficios CORFO (B18).
 *
 * <p>D11: antes devolvía niveles y porcentajes inventados ("SILVER_ELIGIBLE", 5% de
 * rebaja fiscal, tasas de 1,5% a 4,5%) que no salen de ningún programa CORFO. Hasta
 * que el dueño entregue los parámetros oficiales (niveles, requisitos, rebaja, tasa)
 * con su fuente, el simulador responde "sin datos" y no estima ningún beneficio.</p>
 */
@Service
public class CorfoBenefitSimulator {

    public static final String SIN_DATOS = "SIN_DATOS";

    static final String MISSING_PARAMETERS_MESSAGE =
            "Sin datos: faltan los parámetros oficiales del programa CORFO (niveles, requisitos, "
                    + "rebaja y tasa) con su fuente. No se estima ningún beneficio.";

    /**
     * @param passport pasaporte verde de la empresa; se recibe para cuando existan los
     *                 parámetros oficiales, hoy no se usa para estimar nada
     */
    public CorfoBenefitSimulation simulate(GreenPassportDTO passport) {
        return new CorfoBenefitSimulation(SIN_DATOS, null, null, null, false, MISSING_PARAMETERS_MESSAGE);
    }

    /**
     * @param eligibilityStatus      nivel de elegibilidad, o {@code SIN_DATOS}
     * @param taxRebatePercentage    rebaja fiscal en %, o {@code null} sin parámetros
     * @param preferentialCreditRate tasa preferencial en %, o {@code null} sin parámetros
     * @param nextLevelRequirement   requisito del siguiente nivel, o {@code null}
     * @param dataAvailable          {@code false} mientras no haya parámetros oficiales
     * @param message                explicación para mostrar en pantalla
     */
    public record CorfoBenefitSimulation(
            String eligibilityStatus,
            BigDecimal taxRebatePercentage,
            BigDecimal preferentialCreditRate,
            String nextLevelRequirement,
            boolean dataAvailable,
            String message) {
    }
}
