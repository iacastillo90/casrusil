package com.casrusil.siierpai.modules.ai_assistant.application.service;

import com.lowagie.text.Document;
import com.lowagie.text.Paragraph;
import com.lowagie.text.pdf.PdfWriter;
import dev.langchain4j.data.document.parser.apache.tika.ApacheTikaDocumentParser;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * El indexador de documentos usa el parser de Tika que trae langchain4j. Con Tika fijado en la
 * rama 3.2 (y POI 5.4), los tres formatos que acepta siguen leyéndose.
 */
class TikaDocumentParsingTest {

    private final ApacheTikaDocumentParser parser = new ApacheTikaDocumentParser();

    @Test
    void leeTextoPlano() {
        String text = parser.parse(new ByteArrayInputStream(
                "Circular SII sobre boletas de honorarios".getBytes(StandardCharsets.UTF_8))).text();
        assertThat(text).contains("boletas de honorarios");
    }

    @Test
    void leePdf() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document pdf = new Document();
        PdfWriter.getInstance(pdf, out);
        pdf.open();
        pdf.add(new Paragraph("Factura electronica folio 501"));
        pdf.close();

        assertThat(parser.parse(new ByteArrayInputStream(out.toByteArray())).text()).contains("folio 501");
    }

    @Test
    void leeWord() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (XWPFDocument doc = new XWPFDocument()) {
            doc.createParagraph().createRun().setText("Contrato de arriendo de bodega");
            doc.write(out);
        }

        assertThat(parser.parse(new ByteArrayInputStream(out.toByteArray())).text()).contains("arriendo de bodega");
    }
}
