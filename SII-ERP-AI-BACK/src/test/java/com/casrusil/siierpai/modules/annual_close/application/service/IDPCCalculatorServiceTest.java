package com.casrusil.siierpai.modules.annual_close.application.service;

import com.casrusil.siierpai.modules.annual_close.domain.model.TaxRegime;
import com.casrusil.siierpai.modules.integration_chile_data.domain.exception.LegalParameterMissingException;
import com.casrusil.siierpai.modules.integration_chile_data.support.DatedLegalParameters;
import com.casrusil.siierpai.shared.domain.exception.UnprocessableEntityException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * La tasa sale de legal_parameters (mismas filas que V9 y V14, fuente SII
 * preguntas frecuentes 001_140_4708), por año comercial.
 */
class IDPCCalculatorServiceTest {

    private DatedLegalParameters parameters;
    private IDPCCalculatorService service;

    @BeforeEach
    void setUp() {
        parameters = DatedLegalParameters.taxRatesAsSeeded();
        service = new IDPCCalculatorService(parameters);
    }

    @Test
    void regimenGeneral14A_27Porciento() {
        assertThat(service.calculateIDPC(new BigDecimal("1000000"), TaxRegime.REGIME_14A_SEMI_INTEGRADO, 2025))
                .isEqualByComparingTo("270000");
    }

    @Test
    void proPymeGeneral_tasaSegunAnoComercial() {
        BigDecimal rli = new BigDecimal("1000000");
        assertThat(service.calculateIDPC(rli, TaxRegime.REGIME_14D3_PROPYME_GENERAL, 2023)).isEqualByComparingTo("100000");
        assertThat(service.calculateIDPC(rli, TaxRegime.REGIME_14D3_PROPYME_GENERAL, 2025)).isEqualByComparingTo("125000");
        assertThat(service.calculateIDPC(rli, TaxRegime.REGIME_14D3_PROPYME_GENERAL, 2026)).isEqualByComparingTo("125000");
        assertThat(service.calculateIDPC(rli, TaxRegime.REGIME_14D3_PROPYME_GENERAL, 2028)).isEqualByComparingTo("150000");
    }

    @Test
    void tasaCargadaEnLaTabla_seUsaSinCambiarCodigo() {
        // Una tasa nueva cargada en legal_parameters se aplica desde su vigencia.
        parameters.put("IDPC_RATE_GENERAL", "2027-01-01", "0.25");
        assertThat(service.rateFor(TaxRegime.REGIME_14A_SEMI_INTEGRADO, 2026)).isEqualByComparingTo("0.27");
        assertThat(service.rateFor(TaxRegime.REGIME_14A_SEMI_INTEGRADO, 2027)).isEqualByComparingTo("0.25");
    }

    @Test
    void proPymeTransparente_liberadoDeIdpc() {
        assertThat(service.calculateIDPC(new BigDecimal("1000000"), TaxRegime.REGIME_14D8_PROPYME_TRANSPARENTE, 2026))
                .isEqualByComparingTo("0");
    }

    @Test
    void perdida_noPagaImpuesto() {
        assertThat(service.calculateIDPC(new BigDecimal("-5"), TaxRegime.REGIME_14A_SEMI_INTEGRADO, 2026))
                .isEqualByComparingTo("0");
    }

    @Test
    void anoSinTasaCargada_422EnVezDeSuponer() {
        assertThatThrownBy(() -> service.rateFor(TaxRegime.REGIME_14A_SEMI_INTEGRADO, 2019))
                .isInstanceOf(LegalParameterMissingException.class)
                .hasMessageContaining("IDPC_RATE_GENERAL");
        assertThatThrownBy(() -> service.rateFor(TaxRegime.REGIME_14D3_PROPYME_GENERAL, 2019))
                .isInstanceOf(LegalParameterMissingException.class)
                .hasMessageContaining("IDPC_RATE_PROPYME");
        // La tabla del SII llega hasta 2028 (valid_to = 2028-12-31): 2029 no hereda el 15%.
        assertThatThrownBy(() -> service.rateFor(TaxRegime.REGIME_14D3_PROPYME_GENERAL, 2029))
                .isInstanceOf(LegalParameterMissingException.class);
        // Sin filas en la tabla (p. ej. base sin V9): 422, no una tasa por defecto.
        IDPCCalculatorService sinTabla = new IDPCCalculatorService(new DatedLegalParameters());
        assertThatThrownBy(() -> sinTabla.rateFor(TaxRegime.REGIME_14A_SEMI_INTEGRADO, 2026))
                .isInstanceOf(UnprocessableEntityException.class);
    }

    @Test
    void regimenSinCalculo_422() {
        assertThatThrownBy(() -> service.rateFor(TaxRegime.REGIME_RENTA_PRESUNTA, 2026))
                .isInstanceOf(UnprocessableEntityException.class);
        assertThatThrownBy(() -> service.rateFor(null, 2026))
                .isInstanceOf(UnprocessableEntityException.class);
    }
}
