package com.casrusil.siierpai.modules.integration_sii.support;

import org.bouncycastle.asn1.pkcs.PrivateKeyInfo;

import java.math.BigInteger;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.util.Base64;

/**
 * CAF de prueba con la estructura oficial del SII (sin datos de un
 * contribuyente real): {@code AUTORIZACION/CAF/DA + FRMA}, y {@code RSASK}
 * (PEM PKCS#1) y {@code RSAPUBK} como hermanos de {@code CAF}. La llave se
 * genera en cada corrida; la firma FRMA es de relleno porque solo el SII
 * puede firmarla.
 */
public final class SiiTestFixtures {

    public static final String RUT_EMISOR = "76123456-0";

    private SiiTestFixtures() {
    }

    public static KeyPair newRsaKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(1024);
            return generator.generateKeyPair();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public static String pkcs1Pem(KeyPair keyPair) {
        try {
            byte[] pkcs1 = PrivateKeyInfo.getInstance(keyPair.getPrivate().getEncoded())
                    .parsePrivateKey().toASN1Primitive().getEncoded();
            return "-----BEGIN RSA PRIVATE" + " KEY-----\n"
                    + Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(pkcs1)
                    + "\n-----END RSA PRIVATE" + " KEY-----\n";
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** CAF con el formato que entrega el SII (con saltos de línea, como el archivo real). */
    public static String officialCaf(KeyPair keyPair, String rutEmisor, int tipoDte, long desde, long hasta) {
        RSAPublicKey pub = (RSAPublicKey) keyPair.getPublic();
        String modulus = Base64.getEncoder().encodeToString(unsigned(pub.getModulus()));
        String exponent = Base64.getEncoder().encodeToString(unsigned(pub.getPublicExponent()));
        String publicPem = "-----BEGIN PUBLIC KEY-----\n"
                + Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(pub.getEncoded())
                + "\n-----END PUBLIC KEY-----\n";
        return "<?xml version=\"1.0\"?>\n"
                + "<AUTORIZACION>\n"
                + "<CAF version=\"1.0\">\n"
                + "<DA>\n"
                + "<RE>" + rutEmisor + "</RE>\n"
                + "<RS>EMPRESA DE PRUEBA SPA</RS>\n"
                + "<TD>" + tipoDte + "</TD>\n"
                + "<RNG><D>" + desde + "</D><H>" + hasta + "</H></RNG>\n"
                + "<FA>2026-01-15</FA>\n"
                + "<RSAPK><M>" + modulus + "</M><E>" + exponent + "</E></RSAPK>\n"
                + "<IDK>100</IDK>\n"
                + "</DA>\n"
                + "<FRMA algoritmo=\"SHA1withRSA\">" + Base64.getEncoder().encodeToString(new byte[64]) + "</FRMA>\n"
                + "</CAF>\n"
                + "<RSASK>" + pkcs1Pem(keyPair) + "</RSASK>\n"
                + "<RSAPUBK>" + publicPem + "</RSAPUBK>\n"
                + "</AUTORIZACION>\n";
    }

    private static byte[] unsigned(BigInteger value) {
        byte[] bytes = value.toByteArray();
        if (bytes.length > 1 && bytes[0] == 0) {
            byte[] trimmed = new byte[bytes.length - 1];
            System.arraycopy(bytes, 1, trimmed, 0, trimmed.length);
            return trimmed;
        }
        return bytes;
    }
}
