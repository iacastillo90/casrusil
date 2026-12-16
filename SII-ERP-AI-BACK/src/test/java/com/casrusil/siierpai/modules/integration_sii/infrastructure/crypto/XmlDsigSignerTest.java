package com.casrusil.siierpai.modules.integration_sii.infrastructure.crypto;

import com.casrusil.siierpai.modules.integration_sii.domain.model.SiiCertificate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.crypto.dsig.XMLSignatureFactory;
import javax.xml.crypto.dsig.dom.DOMValidateContext;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class XmlDsigSignerTest {

    private XmlDsigSigner xmlDsigSigner;
    private SiiCertificate certificate;

    @BeforeEach
    void setUp() {
        xmlDsigSigner = new XmlDsigSigner();
        certificate = new Pkcs12Handler().loadCertificate(
                getClass().getResourceAsStream("/crypto/test-cert.p12"), "password");
    }

    private static Document parse(String xml) throws Exception {
        DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
        dbf.setNamespaceAware(true);
        return dbf.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.ISO_8859_1)));
    }

    private boolean isValidSignature(Document doc) throws Exception {
        NodeList documentos = doc.getElementsByTagName("Documento");
        for (int i = 0; i < documentos.getLength(); i++) {
            ((Element) documentos.item(i)).setIdAttribute("ID", true);
        }
        NodeList signatures = doc.getElementsByTagNameNS("http://www.w3.org/2000/09/xmldsig#", "Signature");
        DOMValidateContext ctx = new DOMValidateContext(certificate.certificate().getPublicKey(), signatures.item(0));
        // El SII exige RSA-SHA1, que la validación segura del JDK rechaza por defecto.
        ctx.setProperty("org.jcp.xml.dsig.secureValidation", Boolean.FALSE);
        return XMLSignatureFactory.getInstance("DOM").unmarshalXMLSignature(ctx).validate(ctx);
    }

    @Test
    void signXml_ShouldProduceAVerifiableSignature() throws Exception {
        String xml = "<DTE version=\"1.0\"><Documento ID=\"DTE_123\"><Monto>1190</Monto></Documento></DTE>";

        String signedXml = xmlDsigSigner.signXml(xml, "DTE_123", certificate);

        Document doc = parse(signedXml);
        assertEquals(1, doc.getElementsByTagNameNS("http://www.w3.org/2000/09/xmldsig#", "Signature").getLength());
        assertTrue(signedXml.contains("X509Certificate"));
        assertTrue(isValidSignature(doc), "la firma debe validar con la clave pública del certificado");
    }

    @Test
    void signXml_TamperedDocumentFailsValidation() throws Exception {
        String xml = "<DTE version=\"1.0\"><Documento ID=\"DTE_123\"><Monto>1190</Monto></Documento></DTE>";

        String tampered = xmlDsigSigner.signXml(xml, "DTE_123", certificate)
                .replace("<Monto>1190</Monto>", "<Monto>9999</Monto>");

        assertFalse(isValidSignature(parse(tampered)));
    }

    @Test
    void signXml_UnknownReferenceFails() {
        String xml = "<DTE version=\"1.0\"><Documento ID=\"DTE_123\"/></DTE>";

        assertThrows(RuntimeException.class, () -> xmlDsigSigner.signXml(xml, "NO_EXISTE", certificate));
    }
}
