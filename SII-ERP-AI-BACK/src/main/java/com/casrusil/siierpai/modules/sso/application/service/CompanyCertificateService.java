package com.casrusil.siierpai.modules.sso.application.service;

import com.casrusil.siierpai.modules.integration_sii.domain.exception.CertificateValidationException;
import com.casrusil.siierpai.modules.integration_sii.domain.model.ChileanRut;
import com.casrusil.siierpai.modules.integration_sii.domain.model.SiiCertificate;
import com.casrusil.siierpai.modules.integration_sii.infrastructure.crypto.Pkcs12Handler;
import com.casrusil.siierpai.modules.sso.domain.exception.CertificateNotFoundException;
import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.sso.domain.model.CompanyCertificate;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyCertificateRepository;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import com.casrusil.siierpai.shared.domain.exception.ErrorCodes;
import com.casrusil.siierpai.shared.domain.exception.ResourceNotFoundException;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.crypto.SecretCipher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Optional;
import java.util.UUID;

/**
 * Carga y recupera el certificado digital de la empresa (onboarding).
 *
 * <p>
 * Regla de negocio (D8): el certificado digital es de una <b>persona natural</b>
 * (el representante legal o un firmante autorizado), nunca de la sociedad. Por eso
 * se acepta un .p12 cuyo titular tenga un RUT distinto al de la empresa; si
 * coincide (empresa individual) también se acepta. El RUT del titular se guarda
 * como RUT del firmante y es el {@code RutEnvia} del EnvioDTE. Si ese firmante no
 * está autorizado por la empresa lo decide el SII al recibir el envío.
 * </p>
 *
 * <p>
 * Se rechaza: archivo inválido, contraseña incorrecta, certificado vencido o aún no
 * vigente, titular sin RUT legible y titular con RUT de otra persona jurídica.
 * Cada rechazo lleva un código estable de {@link ErrorCodes}.
 * </p>
 *
 * <p>
 * El .p12 y su contraseña se guardan cifrados con {@link SecretCipher}; la
 * contraseña nunca se registra ni se devuelve en respuestas. Hay un certificado
 * por empresa (la de la sesión, {@code CompanyContext}); subir otro lo reemplaza.
 * </p>
 */
@Service
public class CompanyCertificateService {

    private static final Logger log = LoggerFactory.getLogger(CompanyCertificateService.class);
    private static final ZoneId CHILE = ZoneId.of("America/Santiago");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd-MM-yyyy");

    private final CompanyRepository companyRepository;
    private final CompanyCertificateRepository certificateRepository;
    private final Pkcs12Handler pkcs12Handler;
    private final SecretCipher cipher;
    private final Clock clock;

    @org.springframework.beans.factory.annotation.Autowired
    public CompanyCertificateService(CompanyRepository companyRepository,
            CompanyCertificateRepository certificateRepository,
            Pkcs12Handler pkcs12Handler,
            SecretCipher cipher) {
        this(companyRepository, certificateRepository, pkcs12Handler, cipher, Clock.systemUTC());
    }

    CompanyCertificateService(CompanyRepository companyRepository,
            CompanyCertificateRepository certificateRepository,
            Pkcs12Handler pkcs12Handler,
            SecretCipher cipher,
            Clock clock) {
        this.companyRepository = companyRepository;
        this.certificateRepository = certificateRepository;
        this.pkcs12Handler = pkcs12Handler;
        this.cipher = cipher;
        this.clock = clock;
    }

    /**
     * Valida y guarda el certificado del firmante de la empresa.
     *
     * @param companyId empresa de la sesión (CompanyContext)
     * @param pkcs12    contenido del archivo .p12
     * @param password  contraseña del PKCS#12
     * @return datos públicos del certificado (sin contraseña)
     * @throws CertificateValidationException con código estable si no se puede usar
     */
    public CertificateInfo upload(CompanyId companyId, byte[] pkcs12, String password) {
        if (pkcs12 == null || pkcs12.length == 0) {
            throw new CertificateValidationException(ErrorCodes.CERTIFICATE_INVALID_FILE,
                    "El archivo del certificado está vacío.");
        }
        if (password == null || password.isEmpty()) {
            throw new CertificateValidationException(ErrorCodes.CERTIFICATE_PASSWORD_REQUIRED,
                    "La contraseña del certificado es obligatoria.");
        }

        SiiCertificate certificate = pkcs12Handler.loadCertificate(new ByteArrayInputStream(pkcs12), password);

        Instant now = clock.instant();
        if (certificate.validUntil() != null && !certificate.validUntil().isAfter(now)) {
            throw new CertificateValidationException(ErrorCodes.CERTIFICATE_EXPIRED,
                    "El certificado está vencido (venció el " + format(certificate.validUntil())
                            + "). Renuévalo con tu entidad certificadora y vuelve a subirlo.");
        }
        if (certificate.validFrom() != null && certificate.validFrom().isAfter(now)) {
            throw new CertificateValidationException(ErrorCodes.CERTIFICATE_NOT_YET_VALID,
                    "El certificado todavía no está vigente (rige desde el " + format(certificate.validFrom())
                            + ").");
        }

        String signerRut = certificate.rut();
        if (signerRut == null || !ChileanRut.isValid(signerRut)) {
            throw new CertificateValidationException(ErrorCodes.CERTIFICATE_RUT_UNREADABLE,
                    "No se pudo leer el RUT del titular en el certificado. Usa el certificado digital de "
                            + "persona natural que entregó una entidad certificadora acreditada.");
        }
        signerRut = ChileanRut.normalize(signerRut);

        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new ResourceNotFoundException("La empresa de la sesión no existe.")
                        .withErrorCode(ErrorCodes.COMPANY_NOT_FOUND));

        boolean signerIsCompany = signerRut.equals(ChileanRut.normalize(company.getRut()));
        if (!signerIsCompany && ChileanRut.isLegalEntity(signerRut)) {
            throw new CertificateValidationException(ErrorCodes.CERTIFICATE_HOLDER_NOT_NATURAL_PERSON,
                    "El titular del certificado tiene RUT " + signerRut + ", que corresponde a otra empresa. "
                            + "El certificado debe ser de una persona natural: el representante legal o un "
                            + "firmante autorizado de la empresa.");
        }

        String signerName = pkcs12Handler.extractHolderName(certificate.certificate());
        UUID id = certificateRepository.findByCompanyId(companyId.value())
                .map(CompanyCertificate::getId)
                .orElseGet(UUID::randomUUID);
        LocalDate validUntil = toDate(certificate.validUntil());

        certificateRepository.save(new CompanyCertificate(
                id,
                companyId.value(),
                cipher.encryptBytes(pkcs12),
                cipher.encrypt(password),
                validUntil,
                signerRut,
                signerName));

        log.info("Certificado cargado para empresa {} (firmante {}, válido hasta {})",
                companyId.value(), signerRut, validUntil);
        return new CertificateInfo(signerRut, signerRut, signerName, validUntil, signerIsCompany);
    }

    /**
     * Datos públicos del certificado de la empresa, sin descifrarlo.
     */
    public Optional<CertificateInfo> info(CompanyId companyId) {
        return certificateRepository.findByCompanyId(companyId.value())
                .map(stored -> {
                    String rut = stored.getSignerRut();
                    boolean same = rut != null && companyRepository.findById(companyId)
                            .map(c -> ChileanRut.normalize(c.getRut()).equals(ChileanRut.normalize(rut)))
                            .orElse(false);
                    return new CertificateInfo(rut, rut, stored.getSignerName(), stored.getValidUntil(), same);
                });
    }

    /**
     * Recupera y descifra el certificado de la empresa. El RUT del resultado es el
     * RUT del firmante guardado al cargarlo (el que va en RutEnvia).
     *
     * @param companyId empresa
     * @return certificado listo para firmar, o vacío si no está cargado
     * @throws CertificateValidationException ({@code CERTIFICATE_STORED_UNREADABLE}) si
     *                                        el certificado guardado no se puede abrir
     */
    public Optional<SiiCertificate> load(CompanyId companyId) {
        return certificateRepository.findByCompanyId(companyId.value())
                .map(stored -> {
                    SiiCertificate cert;
                    try {
                        byte[] p12 = cipher.decryptBytes(stored.getCertificateData());
                        String password = cipher.decrypt(stored.getPassword());
                        cert = pkcs12Handler.loadCertificate(new ByteArrayInputStream(p12), password);
                    } catch (RuntimeException e) {
                        log.warn("No se pudo abrir el certificado guardado de la empresa {}: {}",
                                companyId.value(), e.getClass().getSimpleName());
                        throw new CertificateValidationException(ErrorCodes.CERTIFICATE_STORED_UNREADABLE,
                                "No se pudo abrir el certificado guardado de la empresa. Vuelve a subirlo en "
                                        + "Onboarding.", e);
                    }
                    String signerRut = stored.getSignerRut();
                    if (signerRut == null || !ChileanRut.isValid(signerRut)) {
                        return cert;
                    }
                    return new SiiCertificate(cert.certificate(), cert.privateKey(),
                            ChileanRut.normalize(signerRut), cert.validFrom(), cert.validUntil());
                });
    }

    /**
     * Certificado de la empresa o {@link CertificateNotFoundException} (422).
     *
     * @param companyId empresa
     * @return certificado de la empresa
     */
    public SiiCertificate require(CompanyId companyId) {
        return load(companyId).orElseThrow(CertificateNotFoundException::new);
    }

    private static String format(Instant instant) {
        return DATE.format(instant.atZone(CHILE));
    }

    private static LocalDate toDate(Instant instant) {
        return instant != null ? instant.atZone(CHILE).toLocalDate() : null;
    }

    /**
     * Datos públicos del certificado cargado.
     *
     * @param rut             RUT del titular (se mantiene por compatibilidad; igual a signerRut)
     * @param signerRut       RUT del firmante: persona natural titular del certificado (RutEnvia)
     * @param signerName      nombre del titular (CN), si viene
     * @param validUntil      fecha de vencimiento
     * @param signerIsCompany true si el RUT del firmante es el de la empresa (empresa individual)
     */
    public record CertificateInfo(String rut, String signerRut, String signerName, LocalDate validUntil,
            boolean signerIsCompany) {
    }
}
