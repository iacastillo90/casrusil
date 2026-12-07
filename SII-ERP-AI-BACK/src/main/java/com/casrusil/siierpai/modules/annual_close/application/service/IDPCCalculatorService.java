package com.casrusil.siierpai.modules.annual_close.application.service;

import com.casrusil.siierpai.modules.annual_close.domain.model.TaxRegime;
import com.casrusil.siierpai.modules.integration_chile_data.domain.model.LegalParameterCode;
import com.casrusil.siierpai.modules.integration_chile_data.domain.port.out.LegalParameterProvider;
import com.casrusil.siierpai.shared.domain.exception.UnprocessableEntityException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

/**
 * Impuesto de Primera Categoría por régimen y año comercial.
 *
 * <p>La tasa se lee de {@code legal_parameters} (V9 y V14), vigente al 1 de enero
 * del año comercial: {@code IDPC_RATE_GENERAL} para el art. 14 A y
 * {@code IDPC_RATE_PROPYME} para el art. 14 D N°3. Cada fila cita su fuente
 * (SII, preguntas frecuentes 001_140_4708). Si no hay una tasa cargada para ese
 * año, responde 422 en vez de suponer una.</p>
 *
 * <p>Reglas del régimen que no son una tasa y quedan en el código:</p>
 * <ul>
 * <li>Art. 14 D N°8 (Pro Pyme Transparente): liberada de IDPC; tributan los
 * propietarios (SII, Regímenes Operación Renta 2025).</li>
 * <li>Renta presunta: cálculo no implementado, 422.</li>
 * </ul>
 */
@Service
public class IDPCCalculatorService {

    private final LegalParameterProvider legalParameters;

    public IDPCCalculatorService(LegalParameterProvider legalParameters) {
        this.legalParameters = legalParameters;
    }

    /** Tasa del IDPC (fracción) para el régimen y el año comercial; 422 si no está cargada. */
    public BigDecimal rateFor(TaxRegime regime, int fiscalYear) {
        if (regime == null) {
            throw new UnprocessableEntityException("El perfil tributario no tiene régimen");
        }
        LocalDate yearStart = LocalDate.of(fiscalYear, 1, 1);
        return switch (regime) {
            case REGIME_14A_SEMI_INTEGRADO -> legalParameters.require(LegalParameterCode.IDPC_RATE_GENERAL, yearStart);
            case REGIME_14D3_PROPYME_GENERAL -> legalParameters.require(LegalParameterCode.IDPC_RATE_PROPYME, yearStart);
            case REGIME_14D8_PROPYME_TRANSPARENTE -> BigDecimal.ZERO;
            case REGIME_RENTA_PRESUNTA -> throw new UnprocessableEntityException(
                    "El cálculo del F22 para renta presunta no está implementado (sus reglas no están en esta versión)");
        };
    }

    public BigDecimal calculateIDPC(BigDecimal rli, TaxRegime regime, int fiscalYear) {
        BigDecimal rate = rateFor(regime, fiscalYear);
        if (rli == null || rli.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO; // sin impuesto sobre pérdida
        }
        return rli.multiply(rate).setScale(0, RoundingMode.HALF_UP);
    }

    /**
     * @deprecated sin año no se puede elegir la tasa correcta; usar
     *             {@link #calculateIDPC(BigDecimal, TaxRegime, int)}. Asume el año
     *             comercial en curso.
     */
    @Deprecated
    public BigDecimal calculateIDPC(BigDecimal rli, TaxRegime regime) {
        return calculateIDPC(rli, regime, java.time.Year.now().getValue());
    }
}
