package com.casrusil.siierpai.modules.integration_sii.infrastructure.xml;

import com.casrusil.siierpai.modules.integration_sii.domain.model.Caf;
import com.casrusil.siierpai.modules.integration_sii.domain.model.SiiCertificate;
import com.casrusil.siierpai.modules.integration_sii.infrastructure.crypto.Pkcs12Handler;
import com.casrusil.siierpai.modules.integration_sii.infrastructure.crypto.TedGenerator;
import com.casrusil.siierpai.modules.integration_sii.infrastructure.crypto.XmlDsigSigner;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceLine;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;

import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.Signature;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A3 / SII-06. El TED firma el texto de DD tal como lo arma TedGenerator (con &amp;apos; y &amp;quot; y con
 * caracteres fuera de ISO-8859-1 convertidos a '?'), pero el DTE firmado que sale de XmlDsigSigner
 * re-serializa el DOM: el DD que queda en el XML ya no es el que se firmó. El SII (y cualquier verificador)
 * verifica FRMT contra el DD del documento. El caso "Asesoria simple" es el control (verde).
 * Rojo hoy para comillas, apóstrofo y comillas tipográficas. Datos sintéticos.
 */
class A3TedCaracteresTest {

    @ParameterizedTest
    @ValueSource(strings = {"Asesoria simple", "Cafe O'Higgins", "Pulgada 3\" acero", "Servicio “premium” – mensual"})
    void frmtValidaContraElDdQueQuedaEnElDteFirmado(String nombreItem) throws Exception {
        SiiCertificate cert;
        try (InputStream is = getClass().getResourceAsStream("/fixtures/dummy.p12")) {
            cert = new Pkcs12Handler().loadCertificate(is, "password");
        }
        CompanyId companyId = CompanyId.random();
        CompanyRepository repo = Mockito.mock(CompanyRepository.class);
        Invoice invoice = Invoice.create(companyId, InvoiceType.FACTURA_ELECTRONICA, 10L, "76123456-7", "76987654-3",
                LocalDate.of(2026, 12, 15), new BigDecimal("1000"), new BigDecimal("190"), new BigDecimal("1190"),
                List.of(new InvoiceLine(1, nombreItem, null, BigDecimal.ONE, new BigDecimal("1000"),
                        new BigDecimal("1000"), "UN")))
                .withReceiverName("Receptor Sintetico SpA");
        String cafXml = "<AUTORIZACION><CAF version=\"1.0\"><DA><RE>76123456-7</RE><RS>Emisor SpA</RS><TD>33</TD>"
                + "<RNG><D>1</D><H>100</H></RNG><FA>2026-01-01</FA><RSAPK><M>MIIB</M><E>AQAB</E></RSAPK>"
                + "<IDK>100</IDK></DA><FRMA algoritmo=\"SHA1withRSA\">AQAB</FRMA></CAF></AUTORIZACION>";
        Caf caf = new Caf(cafXml, 1L, 100L, cert.privateKey(), "33", LocalDate.of(2026, 1, 1), null);

        String ted = new TedGenerator().generateTedXml(invoice, caf);
        String dte = new DteXmlBuilder(repo).buildDte(invoice, ted);
        String signed = new XmlDsigSigner().signXml(dte, DteXmlBuilder.documentId(invoice), cert);

        Matcher dd = Pattern.compile("(?s)<DD>.*</DD>").matcher(signed);
        Matcher frmt = Pattern.compile("<FRMT[^>]*>([^<]+)</FRMT>").matcher(signed);
        assertTrue(dd.find() && frmt.find(), "No se encontró DD/FRMT en el DTE firmado");

        Signature verifier = Signature.getInstance("SHA1withRSA");
        verifier.initVerify(cert.certificate().getPublicKey());
        verifier.update(dd.group().getBytes(StandardCharsets.ISO_8859_1));
        assertTrue(verifier.verify(Base64.getDecoder().decode(frmt.group(1))),
                "El FRMT no valida contra el DD del DTE firmado. DD en el XML: " + dd.group().replaceAll("<CAF.*</CAF>", "<CAF…/>"));
    }
}
