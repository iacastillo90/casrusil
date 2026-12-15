package com.casrusil.siierpai.modules.integration_sii.infrastructure.xml;

import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A3 / SII-12. En boletas los montos de línea son brutos (formato de boletas del SII). Si el documento no trae
 * líneas, DteXmlBuilder escribe una línea con el monto NETO (840) y MntTotal 1000: la suma de líneas no cuadra con
 * el total. Rojo hoy. Datos sintéticos.
 */
class A3BoletaSinLineasTest {

    @Test
    void lineaUnicaDeBoletaEsBruta() {
        Invoice boleta = Invoice.create(CompanyId.random(), InvoiceType.BOLETA_ELECTRONICA, 5L, "76123456-7", null,
                LocalDate.of(2026, 12, 15), new BigDecimal("840"), new BigDecimal("160"), new BigDecimal("1000"), List.of());
        String xml = new DteXmlBuilder(Mockito.mock(CompanyRepository.class)).buildDte(boleta, "");
        assertTrue(xml.contains("<MontoItem>1000</MontoItem>"), "Detalle generado: "
                + xml.replaceAll("(?s).*(<Detalle>.*</Detalle>).*", "$1"));
    }
}
