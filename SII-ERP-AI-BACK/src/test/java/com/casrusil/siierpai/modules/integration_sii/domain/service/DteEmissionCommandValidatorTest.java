package com.casrusil.siierpai.modules.integration_sii.domain.service;

import com.casrusil.siierpai.modules.integration_sii.domain.exception.DteNotImplementedException;
import com.casrusil.siierpai.modules.integration_sii.domain.model.DteEmissionCommand;
import com.casrusil.siierpai.modules.integration_sii.domain.model.DteReference;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.shared.domain.exception.UnprocessableEntityException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DteEmissionCommandValidatorTest {

    private static final LocalDate HOY = LocalDate.of(2026, 11, 30);
    private static final DteEmissionCommand.Line LINEA =
            new DteEmissionCommand.Line("Servicio", null, BigDecimal.ONE, new BigDecimal("10000"), null, false);

    @Test
    void notaDeCreditoSinReferenciaEs422() {
        UnprocessableEntityException ex = assertThrows(UnprocessableEntityException.class,
                () -> DteEmissionCommandValidator.validate(cmd(InvoiceType.NOTA_CREDITO_ELECTRONICA, List.of(), null), HOY));
        assertTrue(ex.getMessage().contains("referenciar"), ex.getMessage());
    }

    @Test
    void notaSinCodRefEs422() {
        DteReference sinCod = new DteReference("33", "10", HOY, null, "x");
        assertThrows(UnprocessableEntityException.class, () -> DteEmissionCommandValidator.validate(
                cmd(InvoiceType.NOTA_DEBITO_ELECTRONICA, List.of(sinCod), null), HOY));
    }

    @Test
    void notaQueSoloCorrigeTextoPuedeIrEnCero() {
        DteEmissionCommand.Line cero = new DteEmissionCommand.Line("Corrige giro", null, BigDecimal.ONE,
                BigDecimal.ZERO, null, false);
        DteEmissionCommand c = new DteEmissionCommand(InvoiceType.NOTA_CREDITO_ELECTRONICA, HOY, "77888999-4",
                "Cliente", null, null, null, List.of(cero),
                List.of(new DteReference("33", "10", HOY, DteReference.COD_CORRIGE_TEXTO, "Giro")), null, null, null);
        assertDoesNotThrow(() -> DteEmissionCommandValidator.validate(c, HOY));
    }

    @Test
    void guiaSinIndicadorDeTrasladoEs422() {
        assertThrows(UnprocessableEntityException.class, () -> DteEmissionCommandValidator.validate(
                cmd(InvoiceType.GUIA_DESPACHO_ELECTRONICA, List.of(), null), HOY));
        assertDoesNotThrow(() -> DteEmissionCommandValidator.validate(
                cmd(InvoiceType.GUIA_DESPACHO_ELECTRONICA, List.of(), 5), HOY));
    }

    @Test
    void exportacionResponde501() {
        assertThrows(DteNotImplementedException.class, () -> DteEmissionCommandValidator.validate(
                cmd(InvoiceType.FACTURA_EXPORTACION_ELECTRONICA, List.of(), null), HOY));
    }

    @Test
    void facturaExigeRutValidoYRazonSocial() {
        DteEmissionCommand malRut = new DteEmissionCommand(InvoiceType.FACTURA_ELECTRONICA, HOY, "77888999-1",
                "Cliente", null, null, null, List.of(LINEA), List.of(), null, null, null);
        assertThrows(UnprocessableEntityException.class, () -> DteEmissionCommandValidator.validate(malRut, HOY));
        DteEmissionCommand sinRazon = new DteEmissionCommand(InvoiceType.FACTURA_ELECTRONICA, HOY, "77888999-4",
                " ", null, null, null, List.of(LINEA), List.of(), null, null, null);
        assertThrows(UnprocessableEntityException.class, () -> DteEmissionCommandValidator.validate(sinRazon, HOY));
    }

    @Test
    void boletaNoExigeReceptor() {
        DteEmissionCommand boleta = new DteEmissionCommand(InvoiceType.BOLETA_ELECTRONICA, HOY, null, null, null,
                null, null, List.of(LINEA), List.of(), null, null, null);
        assertDoesNotThrow(() -> DteEmissionCommandValidator.validate(boleta, HOY));
    }

    @Test
    void fechaFuturaYSinLineasSon422() {
        DteEmissionCommand futura = new DteEmissionCommand(InvoiceType.FACTURA_ELECTRONICA, HOY.plusDays(1),
                "77888999-4", "Cliente", null, null, null, List.of(LINEA), List.of(), null, null, null);
        assertThrows(UnprocessableEntityException.class, () -> DteEmissionCommandValidator.validate(futura, HOY));
        DteEmissionCommand vacia = new DteEmissionCommand(InvoiceType.FACTURA_ELECTRONICA, HOY, "77888999-4",
                "Cliente", null, null, null, List.of(), List.of(), null, null, null);
        assertThrows(UnprocessableEntityException.class, () -> DteEmissionCommandValidator.validate(vacia, HOY));
    }

    @Test
    void rutConDigitoVerificador() {
        assertTrue(DteEmissionCommandValidator.isValidRut("77.888.999-4"));
        assertTrue(DteEmissionCommandValidator.isValidRut("66666666-6"));
        assertFalse(DteEmissionCommandValidator.isValidRut("77888999-K"));
        assertFalse(DteEmissionCommandValidator.isValidRut("abc"));
    }

    @Test
    void totalesBoletaSonBrutosYFacturaNetos() {
        List<DteEmissionCommand.Line> lineas = List.of(
                new DteEmissionCommand.Line("A", null, BigDecimal.ONE, new BigDecimal("11900"), null, false),
                new DteEmissionCommand.Line("B", null, BigDecimal.ONE, new BigDecimal("1000"), null, true));

        DteTotalsCalculator.Totals boleta = DteTotalsCalculator.calculate(InvoiceType.BOLETA_ELECTRONICA, lineas);
        assertEquals(new BigDecimal("10000"), boleta.neto());
        assertEquals(new BigDecimal("1900"), boleta.iva());
        assertEquals(new BigDecimal("1000"), boleta.exento());
        assertEquals(new BigDecimal("12900"), boleta.total());

        DteTotalsCalculator.Totals factura = DteTotalsCalculator.calculate(InvoiceType.FACTURA_ELECTRONICA, lineas);
        assertEquals(new BigDecimal("11900"), factura.neto());
        assertEquals(new BigDecimal("2261"), factura.iva());
        assertEquals(new BigDecimal("15161"), factura.total());

        DteTotalsCalculator.Totals exenta = DteTotalsCalculator.calculate(
                InvoiceType.FACTURA_NO_AFECTA_O_EXENTA_ELECTRONICA, lineas);
        assertEquals(BigDecimal.ZERO, exenta.neto());
        assertEquals(new BigDecimal("12900"), exenta.exento());
        assertEquals(BigDecimal.ZERO.setScale(0), exenta.iva());
    }

    private static DteEmissionCommand cmd(InvoiceType type, List<DteReference> refs, Integer indTraslado) {
        return new DteEmissionCommand(type, HOY, "77888999-4", "Cliente SpA", null, null, null, List.of(LINEA),
                refs, indTraslado, null, null);
    }
}
