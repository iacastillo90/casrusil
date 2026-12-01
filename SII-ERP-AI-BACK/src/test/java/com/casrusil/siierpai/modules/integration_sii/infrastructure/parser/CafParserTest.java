package com.casrusil.siierpai.modules.integration_sii.infrastructure.parser;

import com.casrusil.siierpai.modules.integration_sii.domain.exception.SiiParsingException;
import com.casrusil.siierpai.modules.integration_sii.domain.model.Caf;
import com.casrusil.siierpai.modules.integration_sii.support.SiiTestFixtures;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.Signature;
import java.time.LocalDate;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Issue #39: el CAF real del SII trae RSASK fuera de CAF y en PKCS#1.
 */
class CafParserTest {

    private final CafParser parser = new CafParser();

    @Test
    void parsesOfficialSiiStructureWithPkcs1KeyOutsideCaf() throws Exception {
        KeyPair keys = SiiTestFixtures.newRsaKeyPair();
        String xml = SiiTestFixtures.officialCaf(keys, SiiTestFixtures.RUT_EMISOR, 33, 101, 200);

        Caf caf = parser.parse(xml);

        assertEquals("33", caf.tipoDte());
        assertEquals(101L, caf.rangoDesde());
        assertEquals(200L, caf.rangoHasta());
        assertEquals(LocalDate.of(2026, 1, 15), caf.fechaAutorizacion());
        assertEquals(SiiTestFixtures.RUT_EMISOR, parser.extractRutEmisor(xml));
        assertSameKey(keys, caf);
    }

    @Test
    void parsesPkcs1KeyWithoutPemHeaders() throws Exception {
        KeyPair keys = SiiTestFixtures.newRsaKeyPair();
        String pem = SiiTestFixtures.pkcs1Pem(keys);
        String bare = pem.replaceAll("-----(BEGIN|END) [A-Z ]+-----", "");
        String xml = SiiTestFixtures.officialCaf(keys, SiiTestFixtures.RUT_EMISOR, 61, 1, 5).replace(pem, bare);

        assertSameKey(keys, parser.parse(xml));
    }

    @Test
    void keepsAcceptingLegacyFormatWithPkcs8InsideDa() throws Exception {
        KeyPair keys = SiiTestFixtures.newRsaKeyPair();
        String rsask = Base64.getEncoder().encodeToString(keys.getPrivate().getEncoded());
        String xml = "<AUTORIZACION><CAF version=\"1.0\"><DA><RE>76123456-0</RE><RS>X</RS><TD>33</TD>"
                + "<RNG><D>1</D><H>10</H></RNG><FA>2026-01-01</FA><RSAPK><M>AA==</M><E>AQAB</E></RSAPK>"
                + "<IDK>100</IDK><RSASK>" + rsask + "</RSASK></DA><FRMA algoritmo=\"SHA1withRSA\">AA==</FRMA>"
                + "</CAF></AUTORIZACION>";

        Caf caf = parser.parse(xml);

        assertEquals(10L, caf.rangoHasta());
        assertSameKey(keys, caf);
    }

    @Test
    void readsIso88591FileWithAccents() throws Exception {
        KeyPair keys = SiiTestFixtures.newRsaKeyPair();
        String xml = SiiTestFixtures.officialCaf(keys, SiiTestFixtures.RUT_EMISOR, 39, 1, 50)
                .replace("<?xml version=\"1.0\"?>", "<?xml version=\"1.0\" encoding=\"ISO-8859-1\"?>")
                .replace("EMPRESA DE PRUEBA SPA", "COMPAÑÍA DE PRUEBA");
        String asUploaded = new String(xml.getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.ISO_8859_1);

        assertEquals("39", parser.parse(asUploaded).tipoDte());
    }

    @Test
    void missingPrivateKeyIsAClearParsingError() {
        KeyPair keys = SiiTestFixtures.newRsaKeyPair();
        String xml = SiiTestFixtures.officialCaf(keys, SiiTestFixtures.RUT_EMISOR, 33, 1, 5)
                .replaceAll("(?s)<RSASK>.*</RSASK>", "");

        SiiParsingException ex = assertThrows(SiiParsingException.class, () -> parser.parse(xml));
        assertTrue(ex.getMessage().contains("RSASK"), ex.getMessage());
    }

    @Test
    void invalidXmlOrRangeAreParsingErrors() {
        assertThrows(SiiParsingException.class, () -> parser.parse("no es xml"));
        assertThrows(SiiParsingException.class, () -> parser.parse("<AUTORIZACION/>"));
        KeyPair keys = SiiTestFixtures.newRsaKeyPair();
        String reversed = SiiTestFixtures.officialCaf(keys, SiiTestFixtures.RUT_EMISOR, 33, 10, 5);
        assertThrows(SiiParsingException.class, () -> parser.parse(reversed));
    }

    @Test
    void rejectsDoctypeToPreventXxe() {
        String xxe = "<?xml version=\"1.0\"?><!DOCTYPE x [<!ENTITY e SYSTEM \"file:///etc/passwd\">]>"
                + "<AUTORIZACION><CAF><DA><TD>&e;</TD></DA></CAF></AUTORIZACION>";
        assertThrows(SiiParsingException.class, () -> parser.parse(xxe));
    }

    private static void assertSameKey(KeyPair expected, Caf caf) throws Exception {
        byte[] data = "<DD>prueba</DD>".getBytes(StandardCharsets.ISO_8859_1);
        Signature signer = Signature.getInstance("SHA1withRSA");
        signer.initSign(caf.privateKey());
        signer.update(data);
        byte[] signature = signer.sign();
        Signature verifier = Signature.getInstance("SHA1withRSA");
        verifier.initVerify(expected.getPublic());
        verifier.update(data);
        assertTrue(verifier.verify(signature), "La llave leída del CAF no corresponde a la del archivo");
    }
}
