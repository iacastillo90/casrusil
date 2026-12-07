package com.casrusil.siierpai.modules.integration_sii.infrastructure.xml;

import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Constructor del sobre de envío.
 *
 * <ul>
 * <li>{@code EnvioDTE} ({@code EnvioDTE_v10.xsd}) para facturas, notas y
 * guías.</li>
 * <li>{@code EnvioBOLETA} ({@code EnvioBOLETA_v11.xsd}) para boletas 39/41,
 * que el SII recibe por un servicio distinto.</li>
 * </ul>
 *
 * <p>
 * La carátula informa un {@code SubTotDTE} por cada tipo de documento con la
 * cantidad real de documentos de ese tipo (antes estaba fijo en 33/1). Un
 * sobre no puede mezclar boletas con otros DTE.
 * </p>
 *
 * @since 1.0
 */
@Component
public class EnvioDteBuilder {

    /** RUT del SII como receptor del envío. */
    public static final String RUT_SII = "60803000-K";
    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    /** Documento ya firmado y su tipo, para la carátula. */
    public record SignedDte(int tipoDte, String xml) {
    }

    /**
     * Datos de la carátula.
     *
     * @param fchResol fecha de la resolución que autoriza al emisor (en
     *                 certificación, la fecha de la autorización de pruebas)
     * @param nroResol número de resolución (0 en certificación)
     */
    public record Caratula(String rutEmisor, String rutEnvia, LocalDate fchResol, int nroResol) {
    }

    public String wrap(List<SignedDte> documents, Caratula caratula) {
        if (documents == null || documents.isEmpty()) {
            throw new IllegalArgumentException("El sobre debe contener al menos un documento");
        }
        boolean boletas = isBoleta(documents.get(0).tipoDte());
        for (SignedDte doc : documents) {
            if (isBoleta(doc.tipoDte()) != boletas) {
                throw new IllegalArgumentException("Un sobre no puede mezclar boletas con otros DTE");
            }
        }
        String root = boletas ? "EnvioBOLETA" : "EnvioDTE";

        Map<Integer, Integer> subtotales = new TreeMap<>();
        documents.forEach(doc -> subtotales.merge(doc.tipoDte(), 1, Integer::sum));

        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"ISO-8859-1\"?>");
        // Sin xmlns:xsi ni schemaLocation: un namespace extra en la raíz cambia
        // el SignedInfo del DTE al embeberlo (C14N inclusiva) y la firma no valida.
        sb.append("<").append(root).append(" xmlns=\"http://www.sii.cl/SiiDte\" version=\"1.0\">");
        sb.append("<SetDTE ID=\"SetDoc\">");

        sb.append("<Caratula version=\"1.0\">");
        sb.append("<RutEmisor>").append(DteXmlBuilder.escape(caratula.rutEmisor())).append("</RutEmisor>");
        sb.append("<RutEnvia>").append(DteXmlBuilder.escape(caratula.rutEnvia())).append("</RutEnvia>");
        sb.append("<RutReceptor>").append(RUT_SII).append("</RutReceptor>");
        sb.append("<FchResol>").append(caratula.fchResol().format(DateTimeFormatter.ISO_DATE)).append("</FchResol>");
        sb.append("<NroResol>").append(caratula.nroResol()).append("</NroResol>");
        sb.append("<TmstFirmaEnv>").append(LocalDateTime.now().format(TIMESTAMP)).append("</TmstFirmaEnv>");
        subtotales.forEach((tipo, cantidad) -> sb.append("<SubTotDTE><TpoDTE>").append(tipo)
                .append("</TpoDTE><NroDTE>").append(cantidad).append("</NroDTE></SubTotDTE>"));
        sb.append("</Caratula>");

        documents.forEach(doc -> sb.append(doc.xml()));

        sb.append("</SetDTE>");
        sb.append("</").append(root).append(">");
        return sb.toString();
    }

    private static boolean isBoleta(int tipoDte) {
        return tipoDte == 39 || tipoDte == 41;
    }
}
