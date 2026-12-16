package com.casrusil.siierpai.shared.domain.valueobject;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RutTest {

    @Test
    void validaDigitoVerificadorEnDistintosFormatos() {
        assertTrue(Rut.isValid("76.086.428-5"));
        assertTrue(Rut.isValid("760864285"));
        assertTrue(Rut.isValid("11.111.111-1"));
        assertTrue(Rut.isValid("12.345.678-5"));
        assertTrue(Rut.isValid("10000013-k"));
    }

    @Test
    void rechazaDigitoVerificadorIncorrectoOTextoNoNumerico() {
        assertFalse(Rut.isValid("76.086.428-4"));
        assertFalse(Rut.isValid("12.345.678-K"));
        assertFalse(Rut.isValid("ABC-1"));
        assertFalse(Rut.isValid(""));
        assertFalse(Rut.isValid(null));
    }

    @Test
    void comparaRutSinImportarElFormato() {
        assertTrue(Rut.sameRut("76.086.428-5", "760864285"));
        assertTrue(Rut.sameRut("10000013-k", "10.000.013-K"));
        assertFalse(Rut.sameRut("76.086.428-5", "11.111.111-1"));
        assertFalse(Rut.sameRut(null, ""));
    }

    @Test
    void formateaAlFormatoCanonicoDelSii() {
        org.junit.jupiter.api.Assertions.assertEquals("76123456-0", Rut.format("76.123.456-0"));
        org.junit.jupiter.api.Assertions.assertEquals("10000013-K", Rut.format("10.000.013-k"));
        org.junit.jupiter.api.Assertions.assertEquals("10000013-K", Rut.format("10000013k"));
    }
}
