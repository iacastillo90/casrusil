package com.casrusil.siierpai.modules.integration_sii.infrastructure.parser;

import org.bouncycastle.asn1.pkcs.PrivateKeyInfo;
import org.junit.jupiter.api.Test;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * A3 / SII-10. Un CAF cuya llave privada RSASK no corresponde a la pública RSAPK del bloque DA produce TED que el
 * SII rechaza; hoy CafParser lo acepta sin verificar el par. El primer caso es el control (verde).
 * Llaves generadas en la prueba: ningún CAF real.
 */
class A3CafLlavesTest {

    private static final String D = "-----";

    @Test
    void cafConParCoherenteSeCarga() throws Exception {
        KeyPair a = gen();
        assertDoesNotThrow(() -> new CafParser().parse(caf(a, a)));
    }

    @Test
    void cafConRsaskQueNoCorrespondeARsapkSeRechaza() throws Exception {
        assertThrows(RuntimeException.class, () -> new CafParser().parse(caf(gen(), gen())));
    }

    private static KeyPair gen() throws Exception {
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(512);
        return g.generateKeyPair();
    }

    private static String caf(KeyPair publica, KeyPair privada) throws Exception {
        RSAPublicKey pub = (RSAPublicKey) publica.getPublic();
        Base64.Encoder b64 = Base64.getEncoder();
        byte[] pkcs1 = PrivateKeyInfo.getInstance(privada.getPrivate().getEncoded()).parsePrivateKey()
                .toASN1Primitive().getEncoded();
        return "<?xml version=\"1.0\"?><AUTORIZACION><CAF version=\"1.0\"><DA><RE>76123456-7</RE><RS>EMISOR SINTETICO</RS>"
                + "<TD>33</TD><RNG><D>1</D><H>50</H></RNG><FA>2026-12-01</FA><RSAPK><M>"
                + b64.encodeToString(unsigned(pub.getModulus().toByteArray())) + "</M><E>"
                + b64.encodeToString(pub.getPublicExponent().toByteArray()) + "</E></RSAPK><IDK>100</IDK></DA>"
                + "<FRMA algoritmo=\"SHA1withRSA\">AAAA</FRMA></CAF><RSASK>" + D + "BEGIN RSA PRIVATE KEY" + D + "\n"
                + Base64.getMimeEncoder().encodeToString(pkcs1) + "\n" + D + "END RSA PRIVATE KEY" + D + "</RSASK>"
                + "<RSAPUBK>no-usado</RSAPUBK></AUTORIZACION>";
    }

    private static byte[] unsigned(byte[] b) {
        return b.length > 1 && b[0] == 0 ? java.util.Arrays.copyOfRange(b, 1, b.length) : b;
    }
}
