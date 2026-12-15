package com.casrusil.siierpai.modules.integration_sii.domain.service;

import com.casrusil.siierpai.modules.integration_sii.domain.model.DteEmissionCommand;
import com.casrusil.siierpai.modules.integration_sii.domain.model.DteReference;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

/**
 * A3 / SII-07. Instructivo del set de pruebas (sii.cl/factura_electronica/inst_set_pruebas.pdf): la primera
 * referencia de cada documento del set es TpoDocRef "SET" con RazonRef "CASO xxxx-x", sin CodRef. En una nota
 * de crédito el validador exige CodRef en TODAS las referencias y la rechaza. Rojo hoy. Datos sintéticos.
 */
class A3ReferenciaSetTest {

    @Test
    void notaDeCreditoDelSetConReferenciaSetSinCodRef() {
        LocalDate hoy = LocalDate.of(2026, 12, 15);
        DteEmissionCommand nc = new DteEmissionCommand(InvoiceType.NOTA_CREDITO_ELECTRONICA, hoy,
                "76987654-5", "Receptor Sintetico SpA", "Comercio", "Calle Falsa 123", "Santiago",
                List.of(new DteEmissionCommand.Line("Item devuelto", null, BigDecimal.ONE, new BigDecimal("1000"), null, false)),
                List.of(new DteReference("SET", "1", hoy, null, "CASO 1234-4"),
                        new DteReference("33", "1", hoy, 3, "DEVOLUCION DE MERCADERIAS")),
                null, null, null);
        assertDoesNotThrow(() -> DteEmissionCommandValidator.validate(nc, hoy));
    }
}
