package com.casrusil.siierpai.modules.sso.infrastructure.web;

import com.casrusil.siierpai.modules.sso.domain.model.CompanyCertificate;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyCertificateRepository;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import com.casrusil.siierpai.shared.infrastructure.crypto.SecretCipher;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collections;
import java.util.Map;
import java.util.UUID;

/**
 * Certificado digital (PKCS#12) con que la empresa firma DTE y obtiene el token del SII.
 * El archivo y su clave se guardan cifrados (ver {@link SecretCipher}); nunca se devuelven.
 */
@RestController
@RequestMapping("/api/v1/company/certificate")
@PreAuthorize("hasRole('ADMIN')")
public class CompanyCertificateController {

    static final long MAX_SIZE_BYTES = 100 * 1024;
    private static final ZoneId CHILE = ZoneId.of("America/Santiago");

    private final CompanyCertificateRepository repository;
    private final SecretCipher cipher;
    private final com.casrusil.siierpai.modules.sso.application.service.CompanyVerificationGuard verificationGuard;

    public CompanyCertificateController(CompanyCertificateRepository repository, SecretCipher cipher,
            com.casrusil.siierpai.modules.sso.application.service.CompanyVerificationGuard verificationGuard) {
        this.repository = repository;
        this.cipher = cipher;
        this.verificationGuard = verificationGuard;
    }

    public record CertificateStatus(boolean configured, LocalDate validUntil, boolean expired, boolean encryptedAtRest) {
    }

    @GetMapping
    public CertificateStatus status() {
        UUID companyId = CompanyContext.requireCompanyId().value();
        return repository.findByCompanyId(companyId)
                .map(c -> new CertificateStatus(true, c.getValidUntil(),
                        c.getValidUntil() != null && c.getValidUntil().isBefore(LocalDate.now(CHILE)),
                        cipher.isEnabled()))
                .orElse(new CertificateStatus(false, null, false, cipher.isEnabled()));
    }

    @PostMapping(consumes = "multipart/form-data")
    public ResponseEntity<?> upload(@RequestParam("file") MultipartFile file,
                                    @RequestParam("password") String password) throws IOException {
        UUID companyId = CompanyContext.requireCompanyId().value();
        verificationGuard.requireVerified(CompanyContext.requireCompanyId(), "subir el certificado digital");
        if (file.isEmpty() || file.getSize() > MAX_SIZE_BYTES) {
            return badRequest("El archivo debe ser un certificado .pfx o .p12 de hasta 100 KB.");
        }
        if (password == null || password.isEmpty() || password.length() > 100) {
            return badRequest("Indica la clave del certificado (hasta 100 caracteres).");
        }
        byte[] data = file.getBytes();
        X509Certificate cert;
        try {
            cert = readSigningCertificate(data, password.toCharArray());
        } catch (Exception e) {
            return badRequest("No se pudo abrir el certificado: revisa el archivo y la clave.");
        }
        if (cert == null) {
            return badRequest("El archivo no trae una llave privada para firmar.");
        }
        LocalDate validUntil = cert.getNotAfter().toInstant().atZone(CHILE).toLocalDate();
        if (validUntil.isBefore(LocalDate.now(CHILE))) {
            return badRequest("El certificado venció el " + validUntil + ".");
        }

        UUID id = repository.findByCompanyId(companyId).map(CompanyCertificate::getId).orElse(UUID.randomUUID());
        repository.save(new CompanyCertificate(id, companyId, data, password, validUntil));
        return ResponseEntity.ok(new CertificateStatus(true, validUntil, false, cipher.isEnabled()));
    }

    /** Devuelve el certificado del primer alias con llave privada, o null si no hay. */
    static X509Certificate readSigningCertificate(byte[] data, char[] password) throws Exception {
        KeyStore ks = KeyStore.getInstance("PKCS12");
        ks.load(new ByteArrayInputStream(data), password);
        for (String alias : Collections.list(ks.aliases())) {
            if (ks.isKeyEntry(alias) && ks.getCertificate(alias) instanceof X509Certificate x509) {
                return x509;
            }
        }
        return null;
    }

    private static ResponseEntity<Map<String, String>> badRequest(String message) {
        return ResponseEntity.badRequest().body(Map.of("message", message));
    }
}
