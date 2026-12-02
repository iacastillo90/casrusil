package com.casrusil.siierpai.modules.annual_close.application.service;

import com.casrusil.siierpai.modules.annual_close.domain.model.TaxRegime;
import com.casrusil.siierpai.shared.domain.exception.UnprocessableEntityException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Tasas según la tabla del SII (preguntas frecuentes 001_140_4708), por año comercial. */
class IDPCCalculatorServiceTest {

    private IDPCCalculatorService service;

    @BeforeEach
    void setUp() {
        service = new IDPCCalculatorService();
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
    void anoSinTasaDocumentada_422EnVezDeSuponer() {
        assertThatThrownBy(() -> service.rateFor(TaxRegime.REGIME_14D3_PROPYME_GENERAL, 2029))
                .isInstanceOf(UnprocessableEntityException.class);
        assertThatThrownBy(() -> service.rateFor(TaxRegime.REGIME_RENTA_PRESUNTA, 2026))
                .isInstanceOf(UnprocessableEntityException.class);
    }
}
