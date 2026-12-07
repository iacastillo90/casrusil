package com.casrusil.siierpai.modules.integration_sii.application.service;

import com.casrusil.siierpai.modules.integration_sii.domain.exception.IdempotencyKeyConflictException;
import com.casrusil.siierpai.modules.integration_sii.domain.exception.IdempotencyKeyMismatchException;
import com.casrusil.siierpai.modules.integration_sii.domain.model.Caf;
import com.casrusil.siierpai.modules.integration_sii.domain.model.DteEmission;
import com.casrusil.siierpai.modules.integration_sii.domain.model.DteEmissionCommand;
import com.casrusil.siierpai.modules.integration_sii.domain.model.DteExtras;
import com.casrusil.siierpai.modules.integration_sii.domain.model.DteReference;
import com.casrusil.siierpai.modules.integration_sii.domain.port.out.CafRepository;
import com.casrusil.siierpai.modules.integration_sii.domain.port.out.DteEmissionRepository;
import com.casrusil.siierpai.modules.integration_sii.domain.port.out.DteEmissionRepository.DuplicateIdempotencyKeyException;
import com.casrusil.siierpai.modules.integration_sii.domain.service.DteEmissionCommandValidator;
import com.casrusil.siierpai.modules.integration_sii.domain.service.DteEmissionValidator;
import com.casrusil.siierpai.modules.integration_sii.domain.service.DteInvoiceFactory;
import com.casrusil.siierpai.modules.integration_sii.domain.service.DteTotalsCalculator;
import com.casrusil.siierpai.modules.integration_sii.infrastructure.crypto.TedGenerator;
import com.casrusil.siierpai.modules.integration_sii.infrastructure.xml.DteXmlBuilder;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceLine;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.CreateInvoiceUseCase;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository;
import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import com.casrusil.siierpai.shared.domain.exception.UnprocessableEntityException;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Emisión idempotente de DTE.
 *
 * <p>
 * Garantía: dos peticiones con la misma clave de idempotencia (doble clic,
 * reintento por red) <b>nunca consumen dos folios</b>. La segunda recibe el
 * mismo documento que la primera.
 * </p>
 *
 * <p>
 * Cómo se logra: lo primero que hace la transacción es insertar la reserva
 * {@code (empresa, clave)} con restricción UNIQUE. En PostgreSQL, una segunda
 * inserción concurrente con la misma clave queda bloqueada hasta que la
 * primera transacción termina: si la primera confirma, la segunda falla por
 * clave duplicada y devuelve el documento ya emitido; si la primera falla (sin
 * folio, CAF vencido…), se revierte completa, incluida la reserva, y la clave
 * puede reintentarse. El folio se reserva dentro de la misma transacción, con
 * el bloqueo pesimista de {@code FolioAllocationService}.
 * </p>
 *
 * <p>
 * La misma clave con otros datos responde 422 y no emite nada; si la emisión
 * con esa clave sigue en curso, 409.
 * </p>
 */
@Service
public class DteEmissionService {

    private static final Logger log = LoggerFactory.getLogger(DteEmissionService.class);
    private static final Pattern KEY_PATTERN = Pattern.compile("[A-Za-z0-9._:-]{8,100}");
    /** Tipos propios que se verifican al referenciarlos desde una nota. */
    private static final Set<String> TIPOS_PROPIOS = Set.of("33", "34", "39", "41", "46", "52", "56", "61");
    private static final ObjectMapper CANONICAL = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true)
            .configure(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS, false);

    private final DteEmissionRepository emissionRepository;
    private final CreateInvoiceUseCase createInvoiceUseCase;
    private final InvoiceRepository invoiceRepository;
    private final CafRepository cafRepository;
    private final CompanyRepository companyRepository;
    private final DteEmissionValidator issuerValidator;
    private final TedGenerator tedGenerator;
    private final DteXmlBuilder dteXmlBuilder;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    @org.springframework.beans.factory.annotation.Autowired
    public DteEmissionService(DteEmissionRepository emissionRepository,
            CreateInvoiceUseCase createInvoiceUseCase,
            InvoiceRepository invoiceRepository,
            CafRepository cafRepository,
            CompanyRepository companyRepository,
            DteEmissionValidator issuerValidator,
            TedGenerator tedGenerator,
            DteXmlBuilder dteXmlBuilder,
            PlatformTransactionManager transactionManager) {
        this(emissionRepository, createInvoiceUseCase, invoiceRepository, cafRepository, companyRepository,
                issuerValidator, tedGenerator, dteXmlBuilder, new TransactionTemplate(transactionManager),
                Clock.systemDefaultZone());
    }

    DteEmissionService(DteEmissionRepository emissionRepository,
            CreateInvoiceUseCase createInvoiceUseCase,
            InvoiceRepository invoiceRepository,
            CafRepository cafRepository,
            CompanyRepository companyRepository,
            DteEmissionValidator issuerValidator,
            TedGenerator tedGenerator,
            DteXmlBuilder dteXmlBuilder,
            TransactionTemplate transactionTemplate,
            Clock clock) {
        this.emissionRepository = emissionRepository;
        this.createInvoiceUseCase = createInvoiceUseCase;
        this.invoiceRepository = invoiceRepository;
        this.cafRepository = cafRepository;
        this.companyRepository = companyRepository;
        this.issuerValidator = issuerValidator;
        this.tedGenerator = tedGenerator;
        this.dteXmlBuilder = dteXmlBuilder;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
    }

    /**
     * Resultado de una emisión.
     *
     * @param replayed {@code true} si la clave ya se había usado y se devolvió
     *                 el documento existente sin consumir folio
     */
    public record EmissionResult(DteEmission emission, Invoice invoice, boolean replayed) {
    }

    public EmissionResult emit(String idempotencyKey, DteEmissionCommand command) {
        if (idempotencyKey == null || !KEY_PATTERN.matcher(idempotencyKey).matches()) {
            throw new IllegalArgumentException("Falta el encabezado Idempotency-Key (8 a 100 caracteres: letras, "
                    + "números, punto, guion, dos puntos o guion bajo). Genera uno por documento, p. ej. un UUID.");
        }
        CompanyId companyId = CompanyContext.requireCompanyId();
        String hash = requestHash(command);

        Optional<DteEmission> previous = emissionRepository.findByKey(companyId, idempotencyKey);
        if (previous.isPresent()) {
            return replay(previous.get(), hash);
        }

        LocalDate today = LocalDate.now(clock);
        DteEmissionCommandValidator.validate(command, today);
        issuerValidator.validateIssuer(companyId, command.type());

        try {
            return transactionTemplate.execute(status -> doEmit(companyId, idempotencyKey, hash, command, today));
        } catch (DuplicateIdempotencyKeyException e) {
            // Otra petición con la misma clave terminó primero: se devuelve su documento.
            DteEmission winner = emissionRepository.findByKey(companyId, idempotencyKey)
                    .orElseThrow(() -> e);
            return replay(winner, hash);
        }
    }

    private EmissionResult doEmit(CompanyId companyId, String key, String hash, DteEmissionCommand command,
            LocalDate today) {
        InvoiceType type = command.type();
        DteTotalsCalculator.Totals totals = DteTotalsCalculator.calculate(type, command.lines());
        DteExtras extras = DteInvoiceFactory.buildExtras(command, totals);

        // 1. Reserva de la clave: bloquea a cualquier petición concurrente con la misma clave.
        DteEmission reservation = emissionRepository.insertReservation(new DteEmission(UUID.randomUUID(),
                companyId, key, hash, null, type.getCode(), null, DteEmission.Status.EMITIENDO, null, null,
                extras, Instant.now(clock)));

        validateReferencedDocuments(companyId, command, totals);

        // 2. Documento con folio del CAF (bloqueo pesimista en FolioAllocationService).
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new UnprocessableEntityException("Completa el perfil de la empresa antes de emitir"));
        Invoice saved = createInvoiceUseCase.createInvoice(DteInvoiceFactory.buildInvoice(companyId,
                company.getRut(), company.getRazonSocial(), command, totals, today));

        // 3. Timbre y XML, fijos desde ahora (el PDF y el envío usan estos mismos).
        String tipo = String.valueOf(type.getCode());
        Caf caf = cafRepository.findActiveForFolio(companyId, tipo, saved.getFolio())
                .orElseThrow(() -> new IllegalStateException(
                        "No hay un CAF vigente que cubra el folio " + saved.getFolio() + " del tipo " + tipo));
        LocalDateTime timestamp = LocalDateTime.now(clock).withNano(0);
        String ted = tedGenerator.generateTedXml(saved, caf, timestamp);
        String xml = dteXmlBuilder.buildDte(saved, extras, ted, timestamp);

        DteEmission completed = emissionRepository.save(reservation.completed(saved.getId(), saved.getFolio(), xml, ted));
        log.info("DTE {} folio {} emitido (empresa {})", tipo, saved.getFolio(), companyId);
        return new EmissionResult(completed, saved, false);
    }

    private EmissionResult replay(DteEmission emission, String hash) {
        if (!emission.requestHash().equals(hash)) {
            throw new IdempotencyKeyMismatchException("La clave Idempotency-Key ya se usó para emitir otro documento "
                    + "(tipo " + emission.tipoDte() + ", folio " + emission.folio() + "). Usa una clave nueva por documento.");
        }
        if (emission.status() != DteEmission.Status.EMITIDO || emission.invoiceId() == null) {
            throw new IdempotencyKeyConflictException("La emisión con esta clave todavía está en curso; reintenta en unos segundos.");
        }
        Invoice invoice = transactionTemplate.execute(status -> invoiceRepository.findById(emission.invoiceId())
                .orElseThrow(() -> new IllegalStateException("El documento emitido con esta clave ya no existe")));
        return new EmissionResult(emission, invoice, true);
    }

    /**
     * Una nota que referencia un documento propio debe apuntar a uno que
     * existe; si lo anula (CodRef 1), no puede superar su monto.
     */
    private void validateReferencedDocuments(CompanyId companyId, DteEmissionCommand command,
            DteTotalsCalculator.Totals totals) {
        if (!command.type().requiresReference()) {
            return;
        }
        for (DteReference ref : command.referencias()) {
            String tipo = ref.tpoDocRef().trim();
            if (!TIPOS_PROPIOS.contains(tipo) || !ref.folioRef().trim().matches("\\d{1,18}")) {
                continue;
            }
            Optional<Invoice> original = invoiceRepository.findFirstByCompanyIdAndTypeCodeAndFolio(
                    companyId, Integer.valueOf(tipo), Long.valueOf(ref.folioRef().trim()));
            if (original.isEmpty()) {
                throw new UnprocessableEntityException("El documento referenciado (tipo " + tipo + ", folio "
                        + ref.folioRef().trim() + ") no existe en esta empresa");
            }
            if (ref.codRef() != null && ref.codRef() == DteReference.COD_ANULA
                    && command.type() == InvoiceType.NOTA_CREDITO_ELECTRONICA
                    && original.get().getTotalAmount() != null
                    && totals.total().compareTo(original.get().getTotalAmount()) > 0) {
                throw new UnprocessableEntityException("La nota de crédito (" + totals.total()
                        + ") supera el total del documento que anula (" + original.get().getTotalAmount() + ")");
            }
        }
    }

    static String requestHash(DteEmissionCommand command) {
        try {
            byte[] json = CANONICAL.writeValueAsString(command).getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(json));
        } catch (JsonProcessingException | java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException("No se pudo calcular la huella de la petición", e);
        }
    }

    private static String trim(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
