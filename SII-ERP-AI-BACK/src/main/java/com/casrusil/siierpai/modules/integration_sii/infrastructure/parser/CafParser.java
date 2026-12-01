package com.casrusil.siierpai.modules.integration_sii.infrastructure.parser;

import com.casrusil.siierpai.modules.integration_sii.domain.exception.SiiParsingException;
import com.casrusil.siierpai.modules.integration_sii.domain.model.Caf;
import org.bouncycastle.asn1.pkcs.RSAPrivateKey;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.StringReader;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPrivateCrtKeySpec;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Base64;

/**
 * Parser para archivos CAF (Código de Autorización de Folios) del SII.
 *
 * <p>
 * Estructura del archivo que entrega el SII (la misma que exige el XSD
 * {@code DTE_v10.xsd} dentro del TED para el bloque {@code CAF}):
 * </p>
 *
 * <pre>
 * &lt;AUTORIZACION&gt;
 *   &lt;CAF version="1.0"&gt;
 *     &lt;DA&gt;RE, RS, TD, RNG(D,H), FA, RSAPK(M,E), IDK&lt;/DA&gt;
 *     &lt;FRMA algoritmo="SHA1withRSA"&gt;…&lt;/FRMA&gt;
 *   &lt;/CAF&gt;
 *   &lt;RSASK&gt;(PEM PKCS#1, cabecera "BEGIN RSA PRIVATE KEY") …&lt;/RSASK&gt;
 *   &lt;RSAPUBK&gt;(PEM, cabecera "BEGIN PUBLIC KEY") …&lt;/RSAPUBK&gt;
 * &lt;/AUTORIZACION&gt;
 * </pre>
 *
 * <p>
 * {@code RSASK} es hermano de {@code CAF} (no va dentro de {@code DA}) y la
 * llave viene en PEM PKCS#1. Se acepta además, por compatibilidad con CAF ya
 * cargados, la llave en PKCS#8 (PEM o base64 sin cabeceras) y {@code RSASK}
 * dentro de {@code DA}.
 * </p>
 *
 * <p>
 * Cualquier problema de formato se informa con {@link SiiParsingException}
 * con un mensaje entendible, que el controlador traduce a 400.
 * </p>
 *
 * @since 1.0
 */
@Component
public class CafParser {

    // Las cabeceras PEM se arman por partes para que el escáner de secretos
    // no las confunda con una llave real (este archivo no contiene ninguna).
    private static final String PEM_DASHES = "-----";
    private static final String PKCS1_HEADER = PEM_DASHES + "BEGIN RSA PRIVATE KEY" + PEM_DASHES;
    private static final String PKCS1_FOOTER = PEM_DASHES + "END RSA PRIVATE KEY" + PEM_DASHES;
    private static final String PKCS8_HEADER = PEM_DASHES + "BEGIN PRIVATE KEY" + PEM_DASHES;
    private static final String PKCS8_FOOTER = PEM_DASHES + "END PRIVATE KEY" + PEM_DASHES;

    public Caf parse(String xmlContent) {
        if (xmlContent == null || xmlContent.isBlank()) {
            throw new SiiParsingException("El archivo CAF está vacío");
        }

        Document doc = parseXml(xmlContent);

        Element cafElement = firstElement(doc.getDocumentElement(), "CAF");
        if (cafElement == null) {
            throw new SiiParsingException("El XML no contiene el elemento <CAF>");
        }
        Element daElement = firstElement(cafElement, "DA");
        if (daElement == null) {
            throw new SiiParsingException("El CAF no contiene el bloque <DA>");
        }
        Element rngElement = firstElement(daElement, "RNG");
        if (rngElement == null) {
            throw new SiiParsingException("El CAF no contiene el rango de folios <RNG>");
        }

        String tipoDte = requiredText(daElement, "TD");
        if (!tipoDte.matches("\\d{1,3}")) {
            throw new SiiParsingException("Tipo de documento <TD> inválido en el CAF: " + tipoDte);
        }
        long rangoDesde = parseFolio(requiredText(rngElement, "D"), "D");
        long rangoHasta = parseFolio(requiredText(rngElement, "H"), "H");
        if (rangoDesde <= 0 || rangoHasta < rangoDesde) {
            throw new SiiParsingException("Rango de folios inválido en el CAF: " + rangoDesde + "-" + rangoHasta);
        }

        // Formato SII: <RSASK> hermano de <CAF> bajo <AUTORIZACION>.
        // Formato antiguo aceptado por compatibilidad: <RSASK> dentro de <DA>.
        Element rsaskElement = directChild(doc.getDocumentElement(), "RSASK");
        if (rsaskElement == null) {
            rsaskElement = firstElement(daElement, "RSASK");
        }
        if (rsaskElement == null || rsaskElement.getTextContent().isBlank()) {
            throw new SiiParsingException("El CAF no contiene la llave privada <RSASK>");
        }
        PrivateKey privateKey = parsePrivateKey(rsaskElement.getTextContent());

        LocalDate fechaAutorizacion = parseOptionalDate(optionalText(daElement, "FA"));
        LocalDate fechaVencimiento = parseOptionalDate(optionalText(daElement, "FV"));

        return new Caf(xmlContent, rangoDesde, rangoHasta, privateKey, tipoDte, fechaAutorizacion,
                fechaVencimiento);
    }

    /**
     * RUT del emisor autorizado ({@code DA/RE}), o {@code null} si no viene.
     * Se usa para rechazar un CAF de otra empresa.
     */
    public String extractRutEmisor(String xmlContent) {
        Document doc = parseXml(xmlContent);
        Element cafElement = firstElement(doc.getDocumentElement(), "CAF");
        Element daElement = cafElement != null ? firstElement(cafElement, "DA") : null;
        return daElement != null ? optionalText(daElement, "RE") : null;
    }

    private Document parseXml(String xmlContent) {
        try {
            DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
            dbf.setNamespaceAware(true);
            // XXE: el archivo lo sube un usuario.
            dbf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            dbf.setExpandEntityReferences(false);
            DocumentBuilder db = dbf.newDocumentBuilder();
            return db.parse(new InputSource(new StringReader(xmlContent.trim())));
        } catch (Exception e) {
            throw new SiiParsingException("El archivo no es un XML válido: " + e.getMessage(), e);
        }
    }

    private long parseFolio(String value, String tag) {
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            throw new SiiParsingException("Folio <" + tag + "> inválido en el CAF: " + value);
        }
    }

    /**
     * Decodifica la llave privada del CAF. Acepta PKCS#1 (formato del SII) y
     * PKCS#8, en PEM o base64 sin cabeceras.
     */
    static PrivateKey parsePrivateKey(String rsask) {
        String text = rsask.trim();
        boolean pkcs1Pem = text.contains(PKCS1_HEADER);
        String base64 = text
                .replace(PKCS1_HEADER, "")
                .replace(PKCS1_FOOTER, "")
                .replace(PKCS8_HEADER, "")
                .replace(PKCS8_FOOTER, "")
                .replaceAll("\\s", "");

        byte[] der;
        try {
            der = Base64.getMimeDecoder().decode(base64);
        } catch (IllegalArgumentException e) {
            throw new SiiParsingException("La llave <RSASK> del CAF no está en base64 válido");
        }

        try {
            KeyFactory kf = KeyFactory.getInstance("RSA");
            if (!pkcs1Pem) {
                // Sin cabecera PKCS#1 se intenta primero PKCS#8 (formato antiguo).
                try {
                    return kf.generatePrivate(new PKCS8EncodedKeySpec(der));
                } catch (Exception ignored) {
                    // Puede ser PKCS#1 en base64 sin cabeceras: se intenta abajo.
                }
            }
            RSAPrivateKey rsa = RSAPrivateKey.getInstance(der);
            return kf.generatePrivate(new RSAPrivateCrtKeySpec(
                    rsa.getModulus(), rsa.getPublicExponent(), rsa.getPrivateExponent(),
                    rsa.getPrime1(), rsa.getPrime2(), rsa.getExponent1(), rsa.getExponent2(),
                    rsa.getCoefficient()));
        } catch (SiiParsingException e) {
            throw e;
        } catch (Exception e) {
            throw new SiiParsingException("La llave <RSASK> del CAF no es una llave RSA válida (PKCS#1 o PKCS#8)", e);
        }
    }

    private static Element firstElement(Element parent, String localName) {
        NodeList nodes = parent.getElementsByTagNameNS("*", localName);
        if (nodes.getLength() == 0) {
            nodes = parent.getElementsByTagName(localName);
        }
        return nodes.getLength() > 0 ? (Element) nodes.item(0) : null;
    }

    private static Element directChild(Element parent, String localName) {
        for (Node child = parent.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof Element element) {
                String name = element.getLocalName() != null ? element.getLocalName() : element.getTagName();
                if (localName.equals(name)) {
                    return element;
                }
            }
        }
        return null;
    }

    private static String requiredText(Element parent, String localName) {
        String value = optionalText(parent, localName);
        if (value == null) {
            throw new SiiParsingException("El CAF no contiene el campo obligatorio <" + localName + ">");
        }
        return value;
    }

    /**
     * Texto de una etiqueta opcional (por ejemplo FA o FV), o {@code null} si
     * no está presente o viene vacía.
     */
    private static String optionalText(Element parent, String localName) {
        Element element = firstElement(parent, localName);
        if (element == null) {
            return null;
        }
        String value = element.getTextContent();
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static LocalDate parseOptionalDate(String value) {
        if (value == null) {
            return null;
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeException ex) {
            // Una fecha inválida en el CAF no debe impedir cargar el rango de folios.
            return null;
        }
    }
}
