package com.casrusil.siierpai.modules.integration_sii.infrastructure.parser;

import com.casrusil.siierpai.modules.integration_sii.domain.exception.SiiParsingException;
import com.casrusil.siierpai.modules.integration_sii.domain.model.Caf;
import org.junit.jupiter.api.Test;

import java.security.KeyPairGenerator;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

public class CafParserTest {

    private final CafParser parser = new CafParser();

    public static String cafXml(String prologo) throws Exception {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(1024);
        String key = Base64.getEncoder().encodeToString(kpg.generateKeyPair().getPrivate().getEncoded());
        return prologo + """
                <AUTORIZACION><CAF version="1.0"><DA>
                <RE>76086428-5</RE><RS>EMPRESA DE PRUEBA</RS><TD>33</TD>
                <RNG><D>1</D><H>100</H></RNG><FA>2026-01-01</FA>
                <RSASK>%s</RSASK>
                </DA><FRMA algoritmo="SHA1withRSA">x</FRMA></CAF></AUTORIZACION>
                """.formatted(key);
    }

    @Test
    void leeRangoTipoYRutDelCaf() throws Exception {
        Caf caf = parser.parse(cafXml(""));
        assertEquals("33", caf.tipoDte());
        assertEquals("76086428-5", caf.rutEmisor());
        assertEquals(1L, caf.rangoDesde());
        assertEquals(100L, caf.rangoHasta());
        assertNotNull(caf.privateKey());
    }

    @Test
    void rechazaCafConDoctypeParaEvitarXxe() throws Exception {
        String malicious = cafXml("<?xml version=\"1.0\"?><!DOCTYPE AUTORIZACION [ <!ENTITY x SYSTEM \"file:///etc/passwd\"> ]>");
        assertThrows(SiiParsingException.class, () -> parser.parse(malicious));
    }
}
