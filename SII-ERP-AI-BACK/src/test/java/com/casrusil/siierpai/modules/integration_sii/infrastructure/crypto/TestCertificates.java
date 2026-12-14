package com.casrusil.siierpai.modules.integration_sii.infrastructure.crypto;

import org.bouncycastle.asn1.ASN1EncodableVector;
import org.bouncycastle.asn1.ASN1ObjectIdentifier;
import org.bouncycastle.asn1.DERIA5String;
import org.bouncycastle.asn1.DERSequence;
import org.bouncycastle.asn1.DERTaggedObject;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.asn1.x509.GeneralNames;
import org.bouncycastle.cert.X509v3CertificateBuilder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;

/**
 * Genera en memoria certificados PKCS#12 de prueba con la forma de los que emiten
 * las CA chilenas (RUT del titular en el SAN otherName 1.3.6.1.4.1.8321.1 y/o en
 * SERIALNUMBER). Nada se guarda en el repositorio: claves y contraseñas son
 * desechables y se crean en cada test.
 */
public final class TestCertificates {

    /** Contraseña desechable de los .p12 generados en tests. */
    public static final String PASSWORD = "clave-de-prueba";

    private TestCertificates() {
    }

    /** Builder simple de un certificado de prueba. */
    public static Spec holder(String commonName) {
        return new Spec(commonName);
    }

    public static final class Spec {
        private final String commonName;
        private String sanRut;
        private String serialNumberRut;
        private Instant notBefore = Instant.now().minus(Duration.ofDays(30));
        private Instant notAfter = Instant.now().plus(Duration.ofDays(365));

        private Spec(String commonName) {
            this.commonName = commonName;
        }

        /** RUT en el SubjectAlternativeName otherName con el OID chileno (forma de E-Cert/Acepta). */
        public Spec rutInSan(String rut) {
            this.sanRut = rut;
            return this;
        }

        /** RUT en el atributo SERIALNUMBER del Subject. */
        public Spec rutInSerialNumber(String rut) {
            this.serialNumberRut = rut;
            return this;
        }

        public Spec validity(Instant from, Instant until) {
            this.notBefore = from;
            this.notAfter = until;
            return this;
        }

        public Spec expired() {
            return validity(Instant.now().minus(Duration.ofDays(400)), Instant.now().minus(Duration.ofDays(1)));
        }

        public X509Certificate certificate() {
            return build().certificate;
        }

        /** El .p12 (con clave privada) cifrado con {@link #PASSWORD}. */
        public byte[] p12() {
            return p12(PASSWORD);
        }

        public byte[] p12(String password) {
            Built built = build();
            try {
                KeyStore ks = KeyStore.getInstance("PKCS12");
                ks.load(null, null);
                ks.setKeyEntry("firmante", built.keyPair.getPrivate(), password.toCharArray(),
                        new Certificate[] { built.certificate });
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                ks.store(out, password.toCharArray());
                return out.toByteArray();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }

        private Built build() {
            try {
                KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
                kpg.initialize(2048);
                KeyPair kp = kpg.generateKeyPair();
                StringBuilder dn = new StringBuilder("CN=").append(commonName);
                if (serialNumberRut != null) {
                    dn.append(", SERIALNUMBER=").append(serialNumberRut);
                }
                dn.append(", O=Persona Natural, C=CL");
                X500Name subject = new X500Name(dn.toString());
                X500Name issuer = new X500Name("CN=CA de Prueba, O=Tests, C=CL");
                X509v3CertificateBuilder builder = new JcaX509v3CertificateBuilder(issuer,
                        BigInteger.valueOf(System.nanoTime()), Date.from(notBefore), Date.from(notAfter),
                        subject, kp.getPublic());
                if (sanRut != null) {
                    ASN1EncodableVector otherName = new ASN1EncodableVector();
                    otherName.add(new ASN1ObjectIdentifier(Pkcs12Handler.CHILEAN_RUT_OID));
                    otherName.add(new DERTaggedObject(true, 0, new DERIA5String(sanRut)));
                    builder.addExtension(Extension.subjectAlternativeName, false, new GeneralNames(
                            new GeneralName(GeneralName.otherName, new DERSequence(otherName))));
                }
                X509Certificate cert = new JcaX509CertificateConverter().getCertificate(
                        builder.build(new JcaContentSignerBuilder("SHA256withRSA").build(kp.getPrivate())));
                return new Built(kp, cert);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }
    }

    private record Built(KeyPair keyPair, X509Certificate certificate) {
    }
}
