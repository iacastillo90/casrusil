package com.casrusil.siierpai.modules.fees.application.service;

import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/** B9: una boleta sin folio reconocible no se guarda con folio 0. */
class FeeReceiptParserTest {

    private final FeeReceiptParser parser = new FeeReceiptParser();

    @Test
    void encabezadoNroBoleta_seReconoce() throws Exception {
        var result = parse("Nro. Boleta;Estado;Rut Emisor;Nombre;Fecha;Bruto;Retencion;Liquido\n"
                + "123;Vigente;15555555-5;Prestador;03/12/2026;100.000;15.250;84.750\n");

        assertThat(result.errors()).isEmpty();
        assertThat(result.receipts()).hasSize(1);
        assertThat(result.receipts().get(0).getFolio()).isEqualTo(123L);
    }

    @Test
    void encabezadoDeFolioNoReconocido_rechazaLaFilaYLoInforma() throws Exception {
        var result = parse("Documento;Estado;Rut Emisor;Nombre;Fecha;Bruto;Retencion;Liquido\n"
                + "ABC;Vigente;15555555-5;Prestador;03/12/2026;100.000;15.250;84.750\n");

        assertThat(result.receipts()).isEmpty();
        assertThat(result.errors()).singleElement().asString()
                .contains("Fila 2").contains("número de boleta");
    }

    @Test
    void folioNoNumericoOCero_seRechaza() throws Exception {
        var result = parse("Folio;Estado;Rut Emisor;Nombre;Fecha;Bruto;Retencion;Liquido\n"
                + "0;Vigente;15555555-5;Prestador;03/12/2026;100.000;15.250;84.750\n"
                + "S/N;Vigente;15555555-5;Prestador;03/12/2026;100.000;15.250;84.750\n"
                + "77;Vigente;15555555-5;Prestador;;100.000;15.250;84.750\n");

        assertThat(result.receipts()).isEmpty();
        assertThat(result.errors()).hasSize(3);
        assertThat(result.errors().get(2)).contains("fecha");
    }

    @Test
    void normalizaEncabezados() {
        assertThat(FeeReceiptParser.normalizeHeader("N° Boleta"))
                .isEqualTo(FeeReceiptParser.normalizeHeader("Nro. Boleta"))
                .isEqualTo(FeeReceiptParser.normalizeHeader("NÂ° Boleta"))
                .isEqualTo(FeeReceiptParser.normalizeHeader("Número Boleta"));
        assertThat(FeeReceiptParser.normalizeHeader("Nombre")).isEqualTo("nombre");
    }

    private FeeReceiptParser.ParseResult parse(String csv) throws Exception {
        return parser.parseWithErrors(new ByteArrayInputStream(csv.getBytes(StandardCharsets.ISO_8859_1)),
                CompanyId.random());
    }
}
