package com.casrusil.siierpai.shared.infrastructure.xml;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.TransformerConfigurationException;
import javax.xml.transform.TransformerFactory;

/**
 * Fábricas XML endurecidas contra XXE (entidades externas), expansión de
 * entidades ("billion laughs") y lectura de DTD o esquemas remotos.
 *
 * Todo XML que llega de afuera (CAF subido por el usuario, DTE de proveedores,
 * respuestas del SII) se debe leer con estas fábricas. Los documentos del SII no
 * usan DOCTYPE, así que rechazarlo no afecta ningún flujo legítimo.
 */
public final class SecureXml {

    private SecureXml() {
    }

    public static DocumentBuilderFactory documentBuilderFactory() {
        try {
            DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
            dbf.setNamespaceAware(true);
            dbf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            dbf.setFeature("http://xml.org/sax/features/external-general-entities", false);
            dbf.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            dbf.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            // Algunas implementaciones (Xerces de Apache, que llega como dependencia
            // transitiva) no conocen estos atributos de JAXP 1.5. Con el DOCTYPE
            // prohibido ya no hay forma de declarar entidades, así que son una capa extra.
            setIfSupported(() -> dbf.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, ""));
            setIfSupported(() -> dbf.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, ""));
            dbf.setXIncludeAware(false);
            dbf.setExpandEntityReferences(false);
            return dbf;
        } catch (ParserConfigurationException e) {
            throw new IllegalStateException("No se pudo configurar el lector XML seguro", e);
        }
    }

    public static TransformerFactory transformerFactory() {
        try {
            TransformerFactory tf = TransformerFactory.newInstance();
            tf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            setIfSupported(() -> tf.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, ""));
            setIfSupported(() -> tf.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, ""));
            return tf;
        } catch (TransformerConfigurationException e) {
            throw new IllegalStateException("No se pudo configurar el transformador XML seguro", e);
        }
    }

    private static void setIfSupported(Runnable setter) {
        try {
            setter.run();
        } catch (IllegalArgumentException ignored) {
            // atributo no soportado por esta implementación
        }
    }
}
