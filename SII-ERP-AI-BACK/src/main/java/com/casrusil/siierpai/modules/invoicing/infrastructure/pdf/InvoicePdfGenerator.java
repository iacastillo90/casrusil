package com.casrusil.siierpai.modules.invoicing.infrastructure.pdf;

import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceLine;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.Image;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.io.IOException;
import java.text.NumberFormat;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

@Component
public class InvoicePdfGenerator {

    private static final Font FONT_BOLD = new Font(Font.HELVETICA, 10, Font.BOLD);
    private static final Font FONT_NORMAL = new Font(Font.HELVETICA, 10, Font.NORMAL);
    private static final Font FONT_TITLE = new Font(Font.HELVETICA, 14, Font.BOLD, Color.RED);
    private static final Font FONT_SMALL = new Font(Font.HELVETICA, 8, Font.NORMAL);
    private static final NumberFormat CURRENCY_FORMAT = NumberFormat.getCurrencyInstance(Locale.of("es", "CL"));

    /**
     * Compatibilidad: PDF sin datos de emisor ni referencias. Preferir
     * {@link #generatePdf(DtePdfData)}.
     */
    public byte[] generatePdf(Invoice invoice, byte[] tedImage) {
        return generatePdf(new DtePdfData(invoice, null, null, null, null, null, null, null, null, tedImage));
    }

    /**
     * Representación impresa del DTE: emisor real (perfil de la empresa),
     * título según el tipo, receptor, detalle, referencias, totales y timbre
     * PDF417.
     */
    public byte[] generatePdf(DtePdfData data) {
        Invoice invoice = data.invoice();
        boolean boleta = invoice.getType() != null && invoice.getType().isBoleta();
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            Document document = new Document();
            PdfWriter.getInstance(document, baos);
            document.open();

            // 1. Encabezado: emisor | recuadro rojo (RUT, tipo, folio)
            PdfPTable headerTable = new PdfPTable(2);
            headerTable.setWidthPercentage(100);
            headerTable.setWidths(new float[] { 2, 1 });

            PdfPCell companyCell = new PdfPCell();
            companyCell.setBorder(Rectangle.NO_BORDER);
            DtePdfData.Emisor emisor = data.emisor();
            String razonSocial = emisor != null && notBlank(emisor.razonSocial())
                    ? emisor.razonSocial()
                    : invoice.getIssuerRut();
            companyCell.addElement(new Paragraph(razonSocial, FONT_BOLD));
            if (emisor != null) {
                addIfPresent(companyCell, "Giro: ", emisor.giro());
                addIfPresent(companyCell, "Dirección: ", joinNonBlank(emisor.direccion(), emisor.comuna()));
            }
            headerTable.addCell(companyCell);

            PdfPCell boxCell = new PdfPCell();
            boxCell.setBorder(Rectangle.BOX);
            boxCell.setBorderColor(Color.RED);
            boxCell.setBorderWidth(2f);
            boxCell.setPadding(10);
            boxCell.setHorizontalAlignment(Element.ALIGN_CENTER);
            boxCell.addElement(createCenteredParagraph("R.U.T.: " + invoice.getIssuerRut(), FONT_TITLE));
            boxCell.addElement(createCenteredParagraph(title(invoice), FONT_TITLE));
            boxCell.addElement(createCenteredParagraph("N° " + invoice.getFolio(), FONT_TITLE));
            headerTable.addCell(boxCell);
            document.add(headerTable);
            document.add(new Paragraph("\n"));

            // 2. Receptor
            PdfPTable clientTable = new PdfPTable(1);
            clientTable.setWidthPercentage(100);
            PdfPCell clientCell = new PdfPCell();
            String nombreReceptor = notBlank(invoice.getReceiverName()) ? invoice.getReceiverName() : null;
            if (nombreReceptor != null) {
                clientCell.addElement(new Paragraph("Señor(es): " + nombreReceptor, FONT_BOLD));
            }
            clientCell.addElement(new Paragraph("R.U.T.: " + invoice.getReceiverRut(), FONT_BOLD));
            addIfPresent(clientCell, "Giro: ", data.giroReceptor());
            addIfPresent(clientCell, "Dirección: ", joinNonBlank(data.direccionReceptor(), data.comunaReceptor()));
            clientCell.addElement(new Paragraph(
                    "Fecha Emisión: " + invoice.getDate().format(DateTimeFormatter.ISO_DATE), FONT_NORMAL));
            if (invoice.getDueDate() != null && !invoice.getDueDate().equals(invoice.getDate())) {
                clientCell.addElement(new Paragraph(
                        "Fecha Vencimiento: " + invoice.getDueDate().format(DateTimeFormatter.ISO_DATE), FONT_NORMAL));
            }
            if (data.indTraslado() != null) {
                clientCell.addElement(new Paragraph("Tipo de traslado: " + traslado(data.indTraslado()), FONT_NORMAL));
            }
            clientTable.addCell(clientCell);
            document.add(clientTable);
            document.add(new Paragraph("\n"));

            // 3. Detalle
            PdfPTable detailsTable = new PdfPTable(5);
            detailsTable.setWidthPercentage(100);
            detailsTable.setWidths(new float[] { 4, 1, 1, 1, 1 });
            addHeaderCell(detailsTable, "Descripción");
            addHeaderCell(detailsTable, "Cant.");
            addHeaderCell(detailsTable, "Unid.");
            addHeaderCell(detailsTable, "Precio");
            addHeaderCell(detailsTable, "Total");
            if (invoice.getItems() != null) {
                for (InvoiceLine item : invoice.getItems()) {
                    detailsTable.addCell(new Phrase(item.itemName(), FONT_NORMAL));
                    detailsTable.addCell(new Phrase(item.quantity().stripTrailingZeros().toPlainString(), FONT_NORMAL));
                    detailsTable.addCell(new Phrase(item.unit() != null ? item.unit() : "", FONT_NORMAL));
                    detailsTable.addCell(new Phrase(CURRENCY_FORMAT.format(item.price()), FONT_NORMAL));
                    detailsTable.addCell(new Phrase(CURRENCY_FORMAT.format(
                            item.amount() != null ? item.amount() : item.quantity().multiply(item.price())), FONT_NORMAL));
                }
            }
            document.add(detailsTable);

            // 4. Referencias
            if (!data.referencias().isEmpty()) {
                document.add(new Paragraph("\n"));
                document.add(new Paragraph("Referencias", FONT_BOLD));
                for (DtePdfData.Referencia ref : data.referencias()) {
                    StringBuilder line = new StringBuilder("Tipo ").append(ref.tipoDocumento())
                            .append(" N° ").append(ref.folio());
                    if (ref.fecha() != null) {
                        line.append(" del ").append(ref.fecha().format(DateTimeFormatter.ISO_DATE));
                    }
                    if (ref.codRef() != null) {
                        line.append(" — ").append(codRef(ref.codRef()));
                    }
                    if (notBlank(ref.razon())) {
                        line.append(": ").append(ref.razon());
                    }
                    document.add(new Paragraph(line.toString(), FONT_NORMAL));
                }
            }
            document.add(new Paragraph("\n"));

            // 5. Timbre y totales
            PdfPTable footerTable = new PdfPTable(2);
            footerTable.setWidthPercentage(100);
            footerTable.setWidths(new float[] { 1, 1 });

            PdfPCell tedCell = new PdfPCell();
            tedCell.setBorder(Rectangle.NO_BORDER);
            if (data.tedImage() != null && data.tedImage().length > 0) {
                Image img = Image.getInstance(data.tedImage());
                img.scaleToFit(220, 110);
                tedCell.addElement(img);
                tedCell.addElement(new Paragraph("Timbre Electrónico SII", FONT_SMALL));
                if (notBlank(data.resolucion())) {
                    tedCell.addElement(new Paragraph(data.resolucion(), FONT_SMALL));
                }
                tedCell.addElement(new Paragraph("Verifique documento: www.sii.cl", FONT_SMALL));
            }
            footerTable.addCell(tedCell);

            PdfPCell totalsCell = new PdfPCell();
            totalsCell.setBorder(Rectangle.BOX);
            boolean exento = invoice.getType() != null && invoice.getType().isExento();
            if (!exento && !boleta) {
                totalsCell.addElement(new Paragraph("Neto: " + CURRENCY_FORMAT.format(invoice.getNetAmount()), FONT_BOLD));
            }
            if (exento || data.montoExento().signum() > 0) {
                BigDecimal montoExento = exento ? invoice.getTotalAmount() : data.montoExento();
                totalsCell.addElement(new Paragraph("Exento: " + CURRENCY_FORMAT.format(montoExento), FONT_BOLD));
            }
            if (!exento) {
                String ivaLabel = boleta ? "IVA incluido (19%): " : "IVA (19%): ";
                totalsCell.addElement(new Paragraph(ivaLabel + CURRENCY_FORMAT.format(invoice.getTaxAmount()), FONT_BOLD));
            }
            totalsCell.addElement(new Paragraph("Total: " + CURRENCY_FORMAT.format(invoice.getTotalAmount()), FONT_BOLD));
            footerTable.addCell(totalsCell);
            document.add(footerTable);

            document.close();
            return baos.toByteArray();
        } catch (DocumentException | IOException e) {
            throw new IllegalStateException("No se pudo generar el PDF del documento", e);
        }
    }

    private static String title(Invoice invoice) {
        if (invoice.getType() == null) {
            return "DOCUMENTO TRIBUTARIO ELECTRÓNICO";
        }
        return switch (invoice.getType()) {
            case FACTURA_ELECTRONICA -> "FACTURA ELECTRÓNICA";
            case FACTURA_NO_AFECTA_O_EXENTA_ELECTRONICA -> "FACTURA NO AFECTA O EXENTA ELECTRÓNICA";
            case BOLETA_ELECTRONICA -> "BOLETA ELECTRÓNICA";
            case BOLETA_EXENTA_ELECTRONICA -> "BOLETA NO AFECTA O EXENTA ELECTRÓNICA";
            case GUIA_DESPACHO_ELECTRONICA -> "GUÍA DE DESPACHO ELECTRÓNICA";
            case NOTA_CREDITO_ELECTRONICA -> "NOTA DE CRÉDITO ELECTRÓNICA";
            case NOTA_DEBITO_ELECTRONICA -> "NOTA DE DÉBITO ELECTRÓNICA";
            case FACTURA_COMPRA_ELECTRONICA -> "FACTURA DE COMPRA ELECTRÓNICA";
            case LIQUIDACION_FACTURA_ELECTRONICA -> "LIQUIDACIÓN FACTURA ELECTRÓNICA";
            case FACTURA_EXPORTACION_ELECTRONICA -> "FACTURA DE EXPORTACIÓN ELECTRÓNICA";
            case NOTA_DEBITO_EXPORTACION_ELECTRONICA -> "NOTA DE DÉBITO DE EXPORTACIÓN ELECTRÓNICA";
            case NOTA_CREDITO_EXPORTACION_ELECTRONICA -> "NOTA DE CRÉDITO DE EXPORTACIÓN ELECTRÓNICA";
        };
    }

    /** Glosas de IndTraslado según DTE_v10.xsd. */
    private static String traslado(int ind) {
        return switch (ind) {
            case 1 -> "Operación constituye venta";
            case 2 -> "Venta por efectuar";
            case 3 -> "Consignación";
            case 4 -> "Entrega gratuita";
            case 5 -> "Traslado interno";
            case 6 -> "Otros traslados no venta";
            case 7 -> "Guía de devolución";
            case 8 -> "Traslado para exportación (no venta)";
            case 9 -> "Venta para exportación";
            default -> String.valueOf(ind);
        };
    }

    private static String codRef(int cod) {
        return switch (cod) {
            case 1 -> "Anula documento";
            case 2 -> "Corrige texto";
            case 3 -> "Corrige montos";
            default -> String.valueOf(cod);
        };
    }

    private static void addIfPresent(PdfPCell cell, String label, String value) {
        if (notBlank(value)) {
            cell.addElement(new Paragraph(label + value, FONT_NORMAL));
        }
    }

    private static String joinNonBlank(String a, String b) {
        if (notBlank(a) && notBlank(b)) {
            return a + ", " + b;
        }
        return notBlank(a) ? a : (notBlank(b) ? b : null);
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private Paragraph createCenteredParagraph(String text, Font font) {
        Paragraph p = new Paragraph(text, font);
        p.setAlignment(Element.ALIGN_CENTER);
        return p;
    }

    private void addHeaderCell(PdfPTable table, String text) {
        PdfPCell cell = new PdfPCell(new Phrase(text, FONT_BOLD));
        cell.setBackgroundColor(Color.LIGHT_GRAY);
        cell.setHorizontalAlignment(Element.ALIGN_CENTER);
        table.addCell(cell);
    }
}
