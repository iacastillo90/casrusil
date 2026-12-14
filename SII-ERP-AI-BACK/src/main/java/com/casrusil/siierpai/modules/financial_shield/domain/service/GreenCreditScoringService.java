package com.casrusil.siierpai.modules.financial_shield.domain.service;

import com.casrusil.siierpai.modules.financial_shield.domain.model.GreenScore;
import com.casrusil.siierpai.modules.sustainability.infrastructure.persistence.repository.SustainabilityRecordRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * "Score de Crédito Verde" de la empresa.
 *
 * <p>Sin huella registrada devuelve {@code SIN_DATOS}; con huella pero sin
 * metodología oficial, {@code SIN_PARAMETROS}. Nunca un puntaje ni beneficios
 * inventados.</p>
 */
@Service
public class GreenCreditScoringService {

    public static final String SIN_DATOS = "SIN_DATOS";
    public static final String SIN_PARAMETROS = "SIN_PARAMETROS";

    private final SustainabilityRecordRepository sustainabilityRepository;

    public GreenCreditScoringService(SustainabilityRecordRepository sustainabilityRepository) {
        this.sustainabilityRepository = sustainabilityRepository;
    }

    public GreenScore calculateScore(CompanyId companyId) {
        // 1. Huella de carbono de los últimos 6 meses, solo de esta empresa (C5)
        LocalDateTime now = LocalDateTime.now();
        BigDecimal totalFootprint = sustainabilityRepository.sumCarbonFootprintBetween(companyId.getValue(),
                now.minusMonths(6), now);

        // B30/B18: sin registros de huella no hay base para un puntaje. Antes el nulo pasaba
        // a 0 kg y daba 85 puntos ("Crédito Verde Pre-Aprobado") a una empresa sin datos.
        if (totalFootprint == null) {
            return new GreenScore(0, SIN_DATOS, List.of(), null);
        }

        // D11: aquí había una heurística de demo (base 60, +25 bajo 500 kg) y beneficios
        // inventados ("Acceso a Crédito Verde CORFO", "Tasa Preferencial (0.6%)"). Ningún
        // puntaje ni beneficio tiene fuente: hasta que el dueño entregue la metodología
        // oficial (umbrales, cruce con facturas de energía renovable y beneficios con su
        // fuente) se informa que hay huella medida pero no parámetros para puntuarla.
        return new GreenScore(0, SIN_PARAMETROS, List.of(), totalFootprint);
    }
}
