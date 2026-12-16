package com.casrusil.siierpai.modules.integration_sii.infrastructure.crypto;

import com.casrusil.siierpai.modules.integration_sii.domain.model.SiiCertificate;
import org.apache.xml.security.Init;
import org.apache.xml.security.signature.XMLSignature;
import org.apache.xml.security.transforms.Transforms;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.xml.sax.InputSource;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.ByteArrayOutputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;

/**
 * Componente de Firma Digital XML (XML-DSig).
 * 
 * <p>
 * Implementa el estándar XML Digital Signature para firmar documentos
 * electrónicos según la normativa del SII.
 * 
 * <p>
 * Características:
 * <ul>
 * <li>Firma Enveloped (la firma queda dentro del documento).</li>
 * <li>Uso de algoritmos RSA-SHA1 (estándar SII).</li>
 * <li>Canonicalización y transformación de referencias.</li>
 * </ul>
 * 
 * @see Pkcs12Handler
 * @since 1.0
 */
@Component
public class XmlDsigSigner {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(XmlDsigSigner.class);

    public XmlDsigSigner() {
        log.debug("XmlDsigSigner instantiated");
    }

    static {
        try {
            Init.init();
        } catch (Exception e) {
            org.slf4j.LoggerFactory.getLogger(XmlDsigSigner.class).error("Failed to initialize xmlsec", e);
        }
    }

    public String signXml(String xmlContent, String referenceId, SiiCertificate certificate) {
        try {
            DocumentBuilderFactory dbf = com.casrusil.siierpai.shared.infrastructure.xml.SecureXml.documentBuilderFactory();
            dbf.setNamespaceAware(true);
            DocumentBuilder db = dbf.newDocumentBuilder();
            Document doc = db.parse(new InputSource(new StringReader(xmlContent)));

            // El atributo ID del SII no es de tipo ID para el parser (no hay DTD/XSD),
            // así que la referencia "#<id>" no se podía resolver y la firma fallaba
            // siempre. Se marca explícitamente como atributo ID.
            if (referenceId != null && !referenceId.isEmpty()) {
                markIdAttribute(doc, referenceId);
            }

            XMLSignature signature = new XMLSignature(doc, null, XMLSignature.ALGO_ID_SIGNATURE_RSA_SHA1);

            // Append signature to document root
            doc.getDocumentElement().appendChild(signature.getElement());

            Transforms transforms = new Transforms(doc);
            transforms.addTransform(Transforms.TRANSFORM_ENVELOPED_SIGNATURE);

            String uri = (referenceId == null || referenceId.isEmpty()) ? "" : "#" + referenceId;
            signature.addDocument(uri, transforms,
                    org.apache.xml.security.utils.Constants.ALGO_ID_DIGEST_SHA1);

            signature.addKeyInfo(certificate.certificate());
            signature.addKeyInfo(certificate.certificate().getPublicKey());

            signature.sign(certificate.privateKey());

            return documentToString(doc);

        } catch (Exception e) {
            throw new RuntimeException("Error signing XML", e);
        }
    }

    private static void markIdAttribute(Document doc, String referenceId) {
        org.w3c.dom.NodeList all = doc.getElementsByTagName("*");
        for (int i = 0; i < all.getLength(); i++) {
            org.w3c.dom.Element el = (org.w3c.dom.Element) all.item(i);
            if (referenceId.equals(el.getAttribute("ID"))) {
                el.setIdAttribute("ID", true);
                return;
            }
        }
        throw new IllegalArgumentException("No existe un elemento con ID=" + referenceId + " en el XML a firmar");
    }

    private String documentToString(Document doc) throws Exception {
        TransformerFactory tf = com.casrusil.siierpai.shared.infrastructure.xml.SecureXml.transformerFactory();
        Transformer transformer = tf.newTransformer();
        // CRITICAL: SII requires ISO-8859-1
        transformer.setOutputProperty(javax.xml.transform.OutputKeys.ENCODING, "ISO-8859-1");

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        transformer.transform(new DOMSource(doc), new StreamResult(baos));
        return baos.toString("ISO-8859-1");
    }
}
