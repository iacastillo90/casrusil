package com.casrusil.siierpai.modules.integration_sii.infrastructure.crypto;

import com.casrusil.siierpai.modules.integration_sii.domain.exception.CertificateValidationException;
import com.casrusil.siierpai.modules.integration_sii.domain.model.ChileanRut;
import com.casrusil.siierpai.modules.integration_sii.domain.model.SiiCertificate;
import com.casrusil.siierpai.shared.domain.exception.ErrorCodes;
import org.bouncycastle.asn1.ASN1Encodable;
import org.bouncycastle.asn1.ASN1ObjectIdentifier;
import org.bouncycastle.asn1.ASN1Primitive;
import org.bouncycastle.asn1.ASN1Sequence;
import org.bouncycastle.asn1.ASN1String;
import org.bouncycastle.asn1.ASN1TaggedObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import javax.naming.ldap.LdapName;
import javax.naming.ldap.Rdn;
import javax.security.auth.x500.X500Principal;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.UnrecoverableKeyException;
import java.security.cert.X509Certificate;
import java.util.Collection;
import java.util.Enumeration;
import java.util.List;
import java.util.Optional;

/**
 * Manejador de Certificados Digitales PKCS#12.
 *
 * <p>
 * Carga el certificado digital del firmante (siempre una persona natural: el
 * representante legal o un usuario autorizado de la empresa), extrae su RUT y
 * su nombre, y entrega la clave privada para autenticarse en el SII y firmar.
 * </p>
 *
 * <p>
 * Los errores esperables (archivo inválido, contraseña incorrecta) salen como
 * {@link CertificateValidationException} con código estable y mensaje en
 * español.
 * </p>
 *
 * @since 1.0
 */
@Component
public class Pkcs12Handler {

    private static final Logger log = LoggerFactory.getLogger(Pkcs12Handler.class);

    /** Valor centinela cuando el certificado no contiene un RUT reconocible (p. ej. certificados dummy de test). */
    public static final String UNKNOWN_RUT = "UNKNOWN-RUT";

    /**
     * OID con el que las CA chilenas (E-Cert, Acepta, E-Sign y otras acreditadas)
     * ponen el RUT del titular en un {@code otherName} del SubjectAlternativeName.
     */
    static final String CHILEAN_RUT_OID = "1.3.6.1.4.1.8321.1";

    /** Tipo {@code otherName} en {@link X509Certificate#getSubjectAlternativeNames()}. */
    private static final int SAN_OTHER_NAME = 0;

    public SiiCertificate loadCertificate(String path, String password) {
        try (InputStream is = getInputStream(path)) {
            return loadCertificate(is, password);
        } catch (CertificateValidationException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("Failed to load PKCS12 certificate from path: " + path, e);
        }
    }

    private InputStream getInputStream(String path) throws java.io.FileNotFoundException {
        if (path.startsWith("classpath:")) {
            String resourcePath = path.substring("classpath:".length());
            InputStream is = getClass().getClassLoader().getResourceAsStream(resourcePath);
            if (is == null) {
                throw new java.io.FileNotFoundException("Classpath resource not found: " + resourcePath);
            }
            return is;
        } else {
            return new FileInputStream(path);
        }
    }

    /**
     * Abre el PKCS#12 y devuelve el certificado con la clave privada y el RUT del
     * titular ({@link #UNKNOWN_RUT} si no trae uno legible; quien exige el RUT es
     * el onboarding).
     *
     * @throws CertificateValidationException si la contraseña es incorrecta o el
     *                                        archivo no es un PKCS#12 con clave privada
     */
    public SiiCertificate loadCertificate(InputStream is, String password) {
        if (is == null) {
            throw invalidFile(null);
        }
        if (password == null) {
            throw new CertificateValidationException(ErrorCodes.CERTIFICATE_PASSWORD_REQUIRED,
                    "La contraseña del certificado es obligatoria.");
        }
        KeyStore keystore;
        try {
            keystore = KeyStore.getInstance("PKCS12");
            keystore.load(is, password.toCharArray());
        } catch (IOException e) {
            if (isWrongPassword(e)) {
                throw wrongPassword(e);
            }
            throw invalidFile(e);
        } catch (Exception e) {
            throw invalidFile(e);
        }

        try {
            String alias = findKeyAlias(keystore);
            if (alias == null) {
                throw new CertificateValidationException(ErrorCodes.CERTIFICATE_INVALID_FILE,
                        "El archivo no contiene una clave privada. Sube el certificado completo (.p12 o .pfx) "
                                + "exportado con su clave privada.");
            }
            PrivateKey privateKey = (PrivateKey) keystore.getKey(alias, password.toCharArray());
            if (!(keystore.getCertificate(alias) instanceof X509Certificate cert)) {
                throw invalidFile(null);
            }
            String rut = extractRutFromCert(cert);
            return new SiiCertificate(
                    cert,
                    privateKey,
                    rut,
                    cert.getNotBefore().toInstant(),
                    cert.getNotAfter().toInstant());
        } catch (CertificateValidationException e) {
            throw e;
        } catch (UnrecoverableKeyException e) {
            throw wrongPassword(e);
        } catch (Exception e) {
            throw invalidFile(e);
        }
    }

    private static String findKeyAlias(KeyStore keystore) throws Exception {
        Enumeration<String> aliases = keystore.aliases();
        while (aliases.hasMoreElements()) {
            String alias = aliases.nextElement();
            if (keystore.isKeyEntry(alias)) {
                return alias;
            }
        }
        return null;
    }

    /** El proveedor JDK informa la contraseña mala como IOException con causa UnrecoverableKeyException. */
    private static boolean isWrongPassword(IOException e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof UnrecoverableKeyException) {
                return true;
            }
            String msg = t.getMessage();
            if (msg != null && msg.toLowerCase(java.util.Locale.ROOT).contains("password")) {
                return true;
            }
        }
        return false;
    }

    private static CertificateValidationException wrongPassword(Throwable cause) {
        return new CertificateValidationException(ErrorCodes.CERTIFICATE_WRONG_PASSWORD,
                "La contraseña del certificado es incorrecta.", cause);
    }

    private static CertificateValidationException invalidFile(Throwable cause) {
        return new CertificateValidationException(ErrorCodes.CERTIFICATE_INVALID_FILE,
                "El archivo no es un certificado digital válido. Sube el archivo .p12 o .pfx que entregó "
                        + "la entidad certificadora.", cause);
    }

    /**
     * Extrae el RUT del titular del certificado. Estrategia (en orden):
     * <ol>
     * <li>SubjectAlternativeName {@code otherName} con el OID chileno
     * {@value #CHILEAN_RUT_OID}: es donde las CA acreditadas ponen el RUT de la
     * persona.</li>
     * <li>Campo {@code SERIALNUMBER} (OID 2.5.4.5) del Subject DN.</li>
     * <li>Cualquier otro valor del SubjectAlternativeName que sea un RUT.</li>
     * <li>Búsqueda de un RUT en el Subject DN completo (último recurso).</li>
     * </ol>
     * Solo se acepta un RUT con dígito verificador correcto.
     *
     * @return el RUT normalizado (ej. {@code 12345678-K}) o {@link #UNKNOWN_RUT}
     *         si el certificado no contiene un RUT legible.
     */
    public String extractRutFromCert(X509Certificate cert) {
        Optional<String> rut = fromChileanOtherName(cert)
                .or(() -> fromSubjectSerialNumber(cert))
                .or(() -> fromAnySubjectAlternativeName(cert))
                .or(() -> ChileanRut.findValid(cert.getSubjectX500Principal().getName(X500Principal.RFC2253)));
        if (rut.isPresent()) {
            return rut.get();
        }
        log.warn("No se pudo extraer el RUT del titular del certificado (serie {}).",
                cert.getSerialNumber().toString(16));
        return UNKNOWN_RUT;
    }

    /**
     * Nombre del titular (CN del Subject), o {@code null} si no viene.
     */
    public String extractHolderName(X509Certificate cert) {
        if (cert == null) {
            return null;
        }
        try {
            LdapName ldapName = new LdapName(cert.getSubjectX500Principal().getName(X500Principal.RFC2253));
            for (Rdn rdn : ldapName.getRdns()) {
                if ("CN".equalsIgnoreCase(rdn.getType())) {
                    String cn = String.valueOf(rdn.getValue()).trim();
                    return cn.isEmpty() ? null : cn;
                }
            }
        } catch (Exception e) {
            log.debug("No se pudo leer el CN del certificado: {}", e.getMessage());
        }
        return null;
    }

    private Optional<String> fromSubjectSerialNumber(X509Certificate cert) {
        try {
            String dn = cert.getSubjectX500Principal().getName(X500Principal.RFC2253);
            LdapName ldapName = new LdapName(dn);
            for (Rdn rdn : ldapName.getRdns()) {
                String type = rdn.getType();
                // RFC2253 usa "SERIALNUMBER"; algunos proveedores usan el OID "2.5.4.5".
                if ("SERIALNUMBER".equalsIgnoreCase(type) || "2.5.4.5".equals(type)
                        || "OID.2.5.4.5".equalsIgnoreCase(type)) {
                    Optional<String> rut = ChileanRut.findValid(rdnText(rdn.getValue()));
                    if (rut.isPresent()) {
                        return rut;
                    }
                }
            }
        } catch (Exception e) {
            log.debug("No se pudo parsear el Subject DN para extraer SERIALNUMBER: {}", e.getMessage());
        }
        return Optional.empty();
    }

    /** RFC2253 entrega los atributos sin nombre corto como DER en hexadecimal ({@code #13...}). */
    private static String rdnText(Object value) {
        if (value instanceof byte[] der) {
            try {
                ASN1Primitive p = ASN1Primitive.fromByteArray(der);
                if (p instanceof ASN1String s) {
                    return s.getString();
                }
            } catch (IOException ignored) {
                // se intenta como texto
            }
            return new String(der, java.nio.charset.StandardCharsets.ISO_8859_1);
        }
        return String.valueOf(value);
    }

    private Optional<String> fromChileanOtherName(X509Certificate cert) {
        for (List<?> san : subjectAlternativeNames(cert)) {
            if (san.size() < 2 || !(san.get(0) instanceof Integer type) || type != SAN_OTHER_NAME
                    || !(san.get(1) instanceof byte[] der)) {
                continue;
            }
            try {
                ASN1Sequence seq = otherNameSequence(ASN1Primitive.fromByteArray(der));
                ASN1ObjectIdentifier oid = ASN1ObjectIdentifier.getInstance(seq.getObjectAt(0));
                if (!CHILEAN_RUT_OID.equals(oid.getId())) {
                    continue;
                }
                Optional<String> rut = ChileanRut.findValid(asText(seq.getObjectAt(1)));
                if (rut.isPresent()) {
                    return rut;
                }
            } catch (Exception e) {
                log.debug("otherName del SAN no legible: {}", e.getMessage());
            }
        }
        return Optional.empty();
    }

    private Optional<String> fromAnySubjectAlternativeName(X509Certificate cert) {
        for (List<?> san : subjectAlternativeNames(cert)) {
            if (san.size() < 2) {
                continue;
            }
            Object value = san.get(1);
            String text = value instanceof byte[] bytes
                    ? new String(bytes, java.nio.charset.StandardCharsets.ISO_8859_1)
                    : String.valueOf(value);
            Optional<String> rut = ChileanRut.findValid(text);
            if (rut.isPresent()) {
                return rut;
            }
        }
        return Optional.empty();
    }

    /**
     * El JDK entrega el otherName como DER; según la versión viene como SEQUENCE o
     * con la etiqueta [0] IMPLICIT del GeneralName. Se aceptan ambas formas.
     */
    private static ASN1Sequence otherNameSequence(ASN1Primitive primitive) {
        if (primitive instanceof ASN1TaggedObject tagged) {
            return ASN1Sequence.getInstance(tagged, false);
        }
        return ASN1Sequence.getInstance(primitive);
    }

    /** Desenvuelve [0] EXPLICIT y devuelve el texto del valor (IA5String, UTF8String, etc.). */
    private static String asText(ASN1Encodable value) {
        ASN1Encodable current = value;
        while (current instanceof ASN1TaggedObject tagged) {
            current = tagged.getExplicitBaseObject();
        }
        if (current instanceof ASN1String s) {
            return s.getString();
        }
        return String.valueOf(current);
    }

    private static Collection<List<?>> subjectAlternativeNames(X509Certificate cert) {
        try {
            Collection<List<?>> sans = cert.getSubjectAlternativeNames();
            return sans == null ? List.of() : sans;
        } catch (Exception e) {
            log.debug("No se pudieron leer los SubjectAlternativeNames: {}", e.getMessage());
            return List.of();
        }
    }
}
