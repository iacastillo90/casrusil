package com.casrusil.siierpai.modules.annual_close.application.service;

import com.casrusil.siierpai.modules.compliance.domain.model.TaxRegime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;

class IDPCCalculatorServiceTest {

    private IDPCCalculatorService service;

    @BeforeEach
    void setUp() {
        service = new IDPCCalculatorService();
    }

    @Test
    void calculateIDPC_ForSemiIntegrado_ShouldApply27Percent() {
        BigDecimal rli = new BigDecimal("10000000"); // 10 million
        BigDecimal result = service.calculateIDPC(rli, TaxRegime.GENERAL_14A, 2026);
        
        assertEquals(new BigDecimal("2700000"), result); // 2.7 million
    }

    @Test
    void calculateIDPC_ForProPymeTransparente_ShouldBeZero() {
        BigDecimal rli = new BigDecimal("10000000"); // 10 million
        BigDecimal result = service.calculateIDPC(rli, TaxRegime.PRO_PYME_TRANSPARENTE, 2026);
        
        assertEquals(0, BigDecimal.ZERO.compareTo(result));
    }
}
