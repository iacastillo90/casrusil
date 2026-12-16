package com.casrusil.siierpai.shared.infrastructure.xml;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.xml.sax.InputSource;
import org.xml.sax.SAXParseException;

import java.io.StringReader;

import static org.junit.jupiter.api.Assertions.*;

class SecureXmlTest {

    @Test
    void rechazaDoctypeConEntidadExterna() {
        String xxe = """
                <?xml version="1.0"?>
                <!DOCTYPE foo [ <!ENTITY xxe SYSTEM "file:///etc/passwd"> ]>
                <foo>&xxe;</foo>
                """;
        assertThrows(SAXParseException.class, () -> SecureXml.documentBuilderFactory()
                .newDocumentBuilder().parse(new InputSource(new StringReader(xxe))));
    }

    @Test
    void rechazaExpansionDeEntidadesEnCadena() {
        String bomb = """
                <?xml version="1.0"?>
                <!DOCTYPE lolz [ <!ENTITY lol "lol"><!ENTITY lol2 "&lol;&lol;&lol;&lol;"> ]>
                <lolz>&lol2;</lolz>
                """;
        assertThrows(SAXParseException.class, () -> SecureXml.documentBuilderFactory()
                .newDocumentBuilder().parse(new InputSource(new StringReader(bomb))));
    }

    @Test
    void leeXmlNormalSinDoctype() throws Exception {
        Document doc = SecureXml.documentBuilderFactory().newDocumentBuilder()
                .parse(new InputSource(new StringReader("<DTE><Folio>10</Folio></DTE>")));
        assertEquals("10", doc.getElementsByTagName("Folio").item(0).getTextContent());
    }
}
