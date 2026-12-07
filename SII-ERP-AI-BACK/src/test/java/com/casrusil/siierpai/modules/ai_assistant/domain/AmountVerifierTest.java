package com.casrusil.siierpai.modules.ai_assistant.domain;

import com.casrusil.siierpai.modules.ai_assistant.domain.service.AmountVerifier;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AmountVerifierTest {

    private static final String F29_JSON = "{\"vatDebit\":1677700,\"vatCredit\":722000.00,\"vatPayable\":955700}";

    @Test
    void montoPresenteEnLaFuente_esVerificado() {
        var r = AmountVerifier.verify("El IVA débito de diciembre es $1.677.700 y el crédito $722.000.",
                List.of(F29_JSON), List.of());
        assertTrue(r.ok());
        assertEquals(Set.of(bd(1_677_700), bd(722_000)), r.amounts());
    }

    @Test
    void montoInventadoOSumadoMal_noEsVerificado() {
        // 2.399.700 = débito + crédito (la "trampa" de sumar ventas y compras)
        var r = AmountVerifier.verify("El IVA del mes es $2.399.700.", List.of(F29_JSON), List.of());
        assertFalse(r.ok());
        assertEquals(Set.of(bd(2_399_700)), r.unverified());
    }

    @Test
    void reconoceFormatosHabituales() {
        assertEquals(Set.of(bd(955_700)), AmountVerifier.extractAmounts("a pagar 955.700 pesos"));
        assertEquals(Set.of(bd(955_700)), AmountVerifier.extractAmounts("a pagar 955,700"));
        assertEquals(Set.of(bd(955_700)), AmountVerifier.extractAmounts("a pagar 955700"));
        assertEquals(Set.of(bd(500)), AmountVerifier.extractAmounts("una entrada de $500"));
        assertEquals(Set.of(bd(12_500)), AmountVerifier.extractAmounts("salida de -$12.500"));
    }

    @Test
    void ignoraRutFechasPorcentajesYNumerosChicos() {
        String text = "Cliente 78.333.333-3 (RUT 78333333-3), folio 5001, el 2026-12-05 y el 05/12/2026, "
                + "margen 99,4% , PPM 0,25%, 5 facturas del año 2026.";
        assertTrue(AmountVerifier.extractAmounts(text).isEmpty(), AmountVerifier.extractAmounts(text).toString());
    }

    @Test
    void lasCifrasQueEscribioElUsuarioSonFuenteValida() {
        var r = AmountVerifier.verify("Propongo registrar una salida de $10.000.", List.of(),
                List.of("registra un gasto de 10.000 en café"));
        assertTrue(r.ok());
    }

    @Test
    void respuestaSinMontos() {
        var r = AmountVerifier.verify("No hay empleados registrados.", List.of(), List.of());
        assertTrue(r.ok());
        assertFalse(r.hasAmounts());
    }

    private static BigDecimal bd(long v) {
        return BigDecimal.valueOf(v);
    }
}
