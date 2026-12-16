package com.casrusil.siierpai.modules.fees.application.service;

import com.casrusil.siierpai.modules.fees.domain.model.FeeReceipt;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FeeReceiptParserTest {

    private final FeeReceiptParser parser = new FeeReceiptParser();
    private final CompanyId companyId = new CompanyId(UUID.randomUUID());

    private static final String HEADER =
            "N° Boleta;Estado;Fecha Boleta;Rut Emisor;Razón Social;Monto Bruto;Retencion;Monto Liquido\n";

    @Test
    void leeElCsvDelSiiEnIso88591ConFilasMalasYAnuladas() throws Exception {
        String csv = HEADER
                + "101;VIGENTE;05/03/2026;12.345.678-5;José Peña;100.000;15.250;84.750\n"
                + "102;ANULADA;06/03/2026;12345678-5;José Peña;50000;7625;42375\n"
                + "103;VIGENTE;;12345678-5;José Peña;50000;7625;42375\n"
                + "104;VIGENTE;07/03/2026;rut-malo;Otro;50000;7625;42375\n"
                + "Totales;;;;;150000;22875;127125\n";

        FeeReceiptParser.ParseResult result = parser.parse(
                new ByteArrayInputStream(csv.getBytes(StandardCharsets.ISO_8859_1)), companyId);

        assertThat(result.receipts()).hasSize(2);
        FeeReceipt first = result.receipts().get(0);
        assertThat(first.getFolio()).isEqualTo(101L);
        assertThat(first.getIssuerRut()).isEqualTo("12345678-5");
        assertThat(first.getIssuerName()).isEqualTo("José Peña");
        assertThat(first.getGrossAmount()).isEqualByComparingTo("100000");
        assertThat(first.getRetentionAmount()).isEqualByComparingTo("15250");
        assertThat(result.receipts().get(1).getStatus()).isEqualTo(FeeReceipt.Status.NULLIFIED);

        assertThat(result.rejected()).extracting(FeeReceiptParser.RejectedRow::line).containsExactly(4L, 5L);
        assertThat(result.rejected().get(0).reason()).contains("fecha");
        assertThat(result.rejected().get(1).reason()).contains("RUT");
    }

    @Test
    void aceptaUtf8ConBom() throws Exception {
        String csv = "﻿" + HEADER + "201;VIGENTE;05/03/2026;12345678-5;Ñandú Ltda;10000;1525;8475\n";

        FeeReceiptParser.ParseResult result = parser.parse(
                new ByteArrayInputStream(csv.getBytes(StandardCharsets.UTF_8)), companyId);

        assertThat(result.receipts()).hasSize(1);
        assertThat(result.receipts().get(0).getIssuerName()).isEqualTo("Ñandú Ltda");
        assertThat(result.receipts().get(0).getFolio()).isEqualTo(201L);
    }

    @Test
    void rechazaUnArchivoQueNoEsElRegistroDeHonorarios() {
        String csv = "Tipo Doc;Folio;Monto Neto\n33;1;1000\n";

        assertThatThrownBy(() -> parser.parse(
                new ByteArrayInputStream(csv.getBytes(StandardCharsets.UTF_8)), companyId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("boletas de honorarios");
    }
}
