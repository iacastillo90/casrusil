package com.casrusil.siierpai.modules.integration_sii.infrastructure.crypto;

import com.casrusil.siierpai.modules.integration_sii.domain.model.Caf;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceLine;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.PrivateKey;
import java.security.Signature;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;

/**
 * Generador del Timbre Electrónico DTE (TED).
 *
 * <p>
 * Estructura según {@code DTE_v10.xsd}: {@code TED/DD} con RE, TD, F, FE, RR,
 * RSR (1-40), MNT, IT1 (1-40), CAF y TSTED, y {@code FRMT} con la firma
 * SHA1withRSA del elemento {@code DD} hecha con la llave privada del CAF.
 * </p>
 *
 * <p>
 * El {@code DD} se escribe "aplanado" (sin espacios ni saltos entre
 * etiquetas) y se firma exactamente el mismo texto que se inserta en el XML,
 * codificado en ISO-8859-1. El mismo TED es el contenido del código PDF417.
 * </p>
 *
 * @since 1.0
 */
@Component
public class TedGenerator {

    private static final DateTimeFormatter TSTED = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");
    private static final String RUT_SIN_RECEPTOR = "66666666-6";

    public String generateTedXml(Invoice invoice, Caf caf) {
        return generateTedXml(invoice, caf, LocalDateTime.now());
    }

    /**
     * @param timestamp fecha y hora del timbraje (TSTED); se fija al emitir y
     *                  no cambia en reenvíos
     */
    public String generateTedXml(Invoice invoice, Caf caf, LocalDateTime timestamp) {
        String dd = buildDD(invoice, caf, timestamp);
        byte[] firma = sign(dd, caf.privateKey());
        return "<TED version=\"1.0\">" + dd
                + "<FRMT algoritmo=\"SHA1withRSA\">" + Base64.getEncoder().encodeToString(firma) + "</FRMT>"
                + "</TED>";
    }

    String buildDD(Invoice invoice, Caf caf, LocalDateTime timestamp) {
        String rr = notBlank(invoice.getReceiverRut()) ? invoice.getReceiverRut() : RUT_SIN_RECEPTOR;
        String rsr = firstNonBlank(invoice.getReceiverName(), rr);

        StringBuilder sb = new StringBuilder("<DD>");
        sb.append("<RE>").append(escape(invoice.getIssuerRut())).append("</RE>");
        sb.append("<TD>").append(invoice.getType().getCode()).append("</TD>");
        sb.append("<F>").append(invoice.getFolio()).append("</F>");
        sb.append("<FE>").append(invoice.getDate().format(DateTimeFormatter.ISO_DATE)).append("</FE>");
        sb.append("<RR>").append(escape(rr)).append("</RR>");
        sb.append("<RSR>").append(escape(truncate(rsr, 40))).append("</RSR>");
        sb.append("<MNT>").append(invoice.getTotalAmount().toBigInteger()).append("</MNT>");
        sb.append("<IT1>").append(escape(truncate(firstItemName(invoice), 40))).append("</IT1>");
        sb.append(flatten(extractCafBlock(caf.xmlContent())));
        sb.append("<TSTED>").append(timestamp.format(TSTED)).append("</TSTED>");
        sb.append("</DD>");
        return sb.toString();
    }

    private static String firstItemName(Invoice invoice) {
        if (invoice.getItems() != null && !invoice.getItems().isEmpty()) {
            InvoiceLine first = invoice.getItems().get(0);
            if (notBlank(first.itemName())) {
                return first.itemName();
            }
        }
        return firstNonBlank(invoice.getItemsSummary(), "Detalle");
    }

    private static byte[] sign(String data, PrivateKey privateKey) {
        try {
            Signature signature = Signature.getInstance("SHA1withRSA");
            signature.initSign(privateKey);
            signature.update(data.getBytes(StandardCharsets.ISO_8859_1));
            return signature.sign();
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo firmar el timbre electrónico con la llave del CAF", e);
        }
    }

    /** Bloque {@code <CAF ...>...</CAF>} del archivo de autorización. */
    static String extractCafBlock(String fullXml) {
        int start = fullXml.indexOf("<CAF");
        int endTag = fullXml.indexOf("</CAF>");
        if (start == -1 || endTag == -1) {
            throw new IllegalStateException("CAF inválido: falta el elemento <CAF>");
        }
        return fullXml.substring(start, endTag + "</CAF>".length());
    }

    /** Quita espacios y saltos de línea entre etiquetas. */
    static String flatten(String xml) {
        return xml.replaceAll(">\\s+<", "><").trim();
    }

    private static String truncate(String value, int max) {
        String v = value.trim();
        return v.length() <= max ? v : v.substring(0, max);
    }

    private static String firstNonBlank(String preferred, String fallback) {
        return notBlank(preferred) ? preferred : fallback;
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private static String escape(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;");
    }
}
