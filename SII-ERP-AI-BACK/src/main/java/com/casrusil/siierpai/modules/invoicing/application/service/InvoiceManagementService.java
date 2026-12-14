package com.casrusil.siierpai.modules.invoicing.application.service;

import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.invoicing.domain.dto.UpdateInvoiceCommand;
import com.casrusil.siierpai.modules.invoicing.domain.dto.UpdateInvoiceCommand.UpdateInvoiceLineCommand;
import com.casrusil.siierpai.modules.invoicing.domain.event.InvoiceCreatedEvent;
import com.casrusil.siierpai.modules.invoicing.domain.exception.InvalidInvoiceException;
import com.casrusil.siierpai.modules.invoicing.domain.exception.FolioNotAvailableException;
import com.casrusil.siierpai.modules.invoicing.domain.exception.InvoiceAlreadyExistsException;
import com.casrusil.siierpai.modules.invoicing.domain.exception.InvoiceNotFoundException;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceAuditLog;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceLine;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.CreateInvoiceUseCase;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.ManageInvoiceUseCase;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.SearchInvoicesUseCase;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.UpdateInvoiceUseCase;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.FolioSource;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import com.casrusil.siierpai.modules.invoicing.application.idempotency.IdempotencyKeyHolder;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceIdempotencyStore;
import com.casrusil.siierpai.shared.domain.exception.UnprocessableEntityException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import java.util.regex.Pattern;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class InvoiceManagementService implements ManageInvoiceUseCase, CreateInvoiceUseCase, SearchInvoicesUseCase,
        UpdateInvoiceUseCase {

    private static final List<String> INVOICE_REFERENCE_TYPES = List.of("INVOICE", "FACTURA_AI");

    private final InvoiceRepository invoiceRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final InvoiceAuditTrailService auditTrailService;
    private final AccountingEntryRepository accountingEntryRepository;
    private final FolioSource folioSource;
    private final InvoiceIdempotencyStore idempotencyStore;
    private final TransactionTemplate transactionTemplate;

    private static final Pattern IDEMPOTENCY_KEY = Pattern.compile("[A-Za-z0-9._:-]{8,100}");

    public InvoiceManagementService(InvoiceRepository invoiceRepository,
            ApplicationEventPublisher eventPublisher,
            InvoiceAuditTrailService auditTrailService,
            AccountingEntryRepository accountingEntryRepository,
            FolioSource folioSource,
            InvoiceIdempotencyStore idempotencyStore,
            PlatformTransactionManager transactionManager) {
        this.idempotencyStore = idempotencyStore;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.invoiceRepository = invoiceRepository;
        this.eventPublisher = eventPublisher;
        this.auditTrailService = auditTrailService;
        this.accountingEntryRepository = accountingEntryRepository;
        this.folioSource = folioSource;
    }

    /**
     * Crea un documento. Si la petición HTTP trae {@code Idempotency-Key}
     * (ver {@link IdempotencyKeyHolder}):
     * <ul>
     * <li>misma clave + mismo contenido → devuelve el mismo documento, sin
     * consumir otro folio;</li>
     * <li>misma clave + contenido distinto → 422;</li>
     * <li>misma clave aún en curso → 409.</li>
     * </ul>
     * Sin encabezado, el comportamiento es el de siempre.
     */
    @Override
    public Invoice createInvoice(Invoice invoice) {
        String key = IdempotencyKeyHolder.get();
        if (key == null || key.isBlank() || invoice.getFolio() != null) {
            return transactionTemplate.execute(status -> doCreateInvoice(invoice));
        }
        if (!IDEMPOTENCY_KEY.matcher(key).matches()) {
            throw new InvalidInvoiceException("Idempotency-Key inválida: 8 a 100 caracteres (letras, números, "
                    + "punto, guion, dos puntos o guion bajo)");
        }
        CompanyId companyId = CompanyContext.requireCompanyId();
        String hash = requestHash(invoice);

        Optional<InvoiceIdempotencyStore.Entry> previous = idempotencyStore.find(companyId, key);
        if (previous.isPresent()) {
            return replay(previous.get(), hash);
        }
        try {
            return transactionTemplate.execute(status -> {
                UUID reservation = idempotencyStore.reserve(companyId, key, hash, invoice.getType().getCode());
                Invoice saved = doCreateInvoice(invoice);
                idempotencyStore.complete(reservation, saved.getId(), saved.getFolio());
                return saved;
            });
        } catch (InvoiceIdempotencyStore.KeyAlreadyReservedException e) {
            // Otra petición con la misma clave terminó primero.
            return replay(idempotencyStore.find(companyId, key).orElseThrow(() -> e), hash);
        }
    }

    private Invoice replay(InvoiceIdempotencyStore.Entry entry, String hash) {
        if (!entry.requestHash().equals(hash)) {
            throw new UnprocessableEntityException("La clave Idempotency-Key ya se usó con un documento distinto; "
                    + "usa una clave nueva por documento.");
        }
        if (entry.invoiceId() == null) {
            throw new IllegalStateException("El documento con esta Idempotency-Key todavía se está creando; "
                    + "reintenta en unos segundos.");
        }
        return transactionTemplate.execute(status -> invoiceRepository.findById(entry.invoiceId())
                .orElseThrow(() -> new InvoiceNotFoundException("Invoice not found")));
    }

    /** Huella del contenido del documento (sin id, que se genera en cada petición). */
    static String requestHash(Invoice invoice) {
        StringBuilder sb = new StringBuilder();
        sb.append(invoice.getType() != null ? invoice.getType().getCode() : "").append('|')
                .append(invoice.getIssuerRut()).append('|')
                .append(invoice.getReceiverRut()).append('|')
                .append(invoice.getReceiverName()).append('|')
                .append(invoice.getBusinessName()).append('|')
                .append(invoice.getDate()).append('|')
                .append(plain(invoice.getNetAmount())).append('|')
                .append(plain(invoice.getTaxAmount())).append('|')
                .append(plain(invoice.getTotalAmount())).append('|')
                .append(invoice.getTransactionType()).append('|')
                .append(invoice.getCurrency());
        for (InvoiceLine line : invoice.getItems()) {
            sb.append("|L:").append(line.itemName()).append(';').append(line.itemCode()).append(';')
                    .append(plain(line.quantity())).append(';').append(plain(line.price())).append(';')
                    .append(plain(line.amount())).append(';').append(line.unit());
        }
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(sb.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String plain(BigDecimal value) {
        return value == null ? "" : value.stripTrailingZeros().toPlainString();
    }

    private Invoice doCreateInvoice(Invoice invoice) {
        CompanyId companyId = CompanyContext.requireCompanyId();

        if (!invoice.getCompanyId().equals(companyId)) {
            throw new InvalidInvoiceException("Invoice company ID does not match current context");
        }

        Invoice invoiceToSave = invoice;
        if (invoice.getFolio() == null) {
            Long assignedFolio = folioSource.reserveNextFolio(companyId, invoice.getType().getCode())
                    .orElseThrow(() -> new FolioNotAvailableException(invoice.getType().getCode()));
            // Folio asignado aquí desde un CAF propio: es una emisión de este sistema.
            invoiceToSave = invoice.withFolio(assignedFolio).withOrigin(Invoice.ORIGIN_DTE_EMISSION);
        }

        if (invoiceRepository.existsByCompanyIdAndTypeCodeAndFolioAndIssuerRut(
                companyId, invoiceToSave.getType().getCode(), invoiceToSave.getFolio(),
                invoiceToSave.getIssuerRut())) {
            throw new InvoiceAlreadyExistsException("Invoice already exists: " + invoiceToSave.getFolio());
        }

        Invoice savedInvoice = invoiceRepository.save(invoiceToSave);
        auditTrailService.record(companyId, savedInvoice.getId(), InvoiceAuditLog.ACTION_CREATED,
                "Invoice folio " + savedInvoice.getFolio() + " created");
        eventPublisher.publishEvent(new InvoiceCreatedEvent(savedInvoice));
        return savedInvoice;
    }

    @Override
    @Transactional
    public Invoice updateInvoice(UUID id, UpdateInvoiceCommand command) {
        CompanyId companyId = CompanyContext.requireCompanyId();

        Invoice existing = invoiceRepository.findById(id)
                .filter(invoice -> invoice.getCompanyId().equals(companyId))
                .orElseThrow(() -> new InvoiceNotFoundException("Invoice not found"));

        BigDecimal netAmount = requireNonNegative(command.netAmount(), "netAmount");
        BigDecimal taxAmount = requireNonNegative(command.taxAmount(), "taxAmount");
        BigDecimal totalAmount = requirePositive(command.totalAmount(), "totalAmount");

        boolean amountsChanged = hasChanged(existing.getNetAmount(), netAmount)
                || hasChanged(existing.getTaxAmount(), taxAmount)
                || hasChanged(existing.getTotalAmount(), totalAmount);

        if (amountsChanged && hasAccountingEntries(companyId, existing.getFolio())) {
            throw new IllegalStateException(
                    "Invoice " + existing.getFolio() + " has accounting entries; amounts cannot be updated");
        }

        InvoiceType type = existing.getType() != null
                ? existing.getType()
                : resolveType(command.type() != null ? command.type() : "FACTURA");

        Invoice updated = new Invoice(
                existing.getId(),
                companyId,
                type,
                existing.getFolio(),
                hasText(command.issuerRut()) ? command.issuerRut().trim() : existing.getIssuerRut(),
                hasText(command.clientRut()) ? command.clientRut().trim() : existing.getReceiverRut(),
                hasText(command.recipientName()) ? command.recipientName().trim() : existing.getBusinessName(),
                hasText(command.issueDate()) ? parseIssueDate(command.issueDate()) : existing.getDate(),
                // B33: un vencimiento del documento se conserva; uno calculado por plazo se
                // vuelve a calcular al guardar (por si cambió la fecha de emisión).
                keepsDocumentDueDate(existing) ? existing.getDueDate() : null,
                netAmount,
                taxAmount,
                totalAmount,
                existing.getFixedAssetAmount(),
                existing.getCommonUseVatAmount(),
                existing.getOrigin(),
                existing.getTransactionType(),
                existing.getStatus(),
                buildLines(command.lines()),
                existing.getCurrency());

        if (keepsDocumentDueDate(existing)) {
            updated.applyDueDateSource(existing.getDueDateSource());
        }
        Invoice savedInvoice = invoiceRepository.save(updated);
        auditTrailService.record(companyId, savedInvoice.getId(), InvoiceAuditLog.ACTION_UPDATED,
                "Invoice folio " + savedInvoice.getFolio() + " updated");
        return savedInvoice;
    }

    @Override
    public Invoice getInvoice(UUID id) {
        CompanyId companyId = CompanyContext.requireCompanyId();
        return invoiceRepository.findById(id)
                .filter(invoice -> invoice.getCompanyId().equals(companyId))
                .orElseThrow(() -> new InvoiceNotFoundException("Invoice not found"));
    }

    @Override
    public List<Invoice> getInvoices() {
        CompanyId companyId = CompanyContext.requireCompanyId();
        return invoiceRepository.findByCompanyId(companyId);
    }

    @Override
    public List<Invoice> getInvoicesByCompany(CompanyId companyId) {
        return invoiceRepository.findByCompanyId(companyId);
    }

    private boolean hasAccountingEntries(CompanyId companyId, Long folio) {
        if (folio == null) {
            return false;
        }
        return !accountingEntryRepository
                .findByCompanyIdAndReferenceTypeInAndReferenceId(companyId, INVOICE_REFERENCE_TYPES,
                        String.valueOf(folio))
                .isEmpty();
    }

    private List<InvoiceLine> buildLines(List<UpdateInvoiceLineCommand> commands) {
        if (commands == null || commands.isEmpty()) {
            throw new InvalidInvoiceException("At least one invoice line is required");
        }

        List<InvoiceLine> lines = new ArrayList<>(commands.size());
        int lineNumber = 1;
        for (UpdateInvoiceLineCommand command : commands) {
            if (command == null) {
                throw new InvalidInvoiceException("Invoice lines cannot be null");
            }
            if (!hasText(command.description())) {
                throw new InvalidInvoiceException("Line description is required");
            }
            BigDecimal quantity = requirePositive(command.quantity(), "line quantity");
            BigDecimal unitPrice = requireNonNegative(command.unitPrice(), "line unitPrice");
            BigDecimal amount = command.lineTotal() != null
                    ? requireNonNegative(command.lineTotal(), "line lineTotal")
                    : quantity.multiply(unitPrice);
            lines.add(new InvoiceLine(lineNumber++, command.description().trim(), null, quantity, unitPrice, amount,
                    "UN"));
        }
        return lines;
    }

    private InvoiceType resolveType(String rawType) {
        String normalized = rawType.trim().toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case "FACTURA", "FACTURA_ELECTRONICA" -> InvoiceType.FACTURA_ELECTRONICA;
            case "BOLETA", "BOLETA_ELECTRONICA" -> InvoiceType.BOLETA_ELECTRONICA;
            default -> {
                try {
                    yield InvoiceType.fromCode(Integer.parseInt(normalized));
                } catch (IllegalArgumentException ex) {
                    throw new InvalidInvoiceException("Unsupported invoice type: " + rawType);
                }
            }
        };
    }

    private LocalDate parseIssueDate(String value) {
        String trimmed = value.trim();
        try {
            return LocalDate.parse(trimmed);
        } catch (DateTimeException ignored) {
            try {
                return OffsetDateTime.parse(trimmed).toLocalDate();
            } catch (DateTimeException ex) {
                throw new InvalidInvoiceException("Invalid issueDate: " + value);
            }
        }
    }

    private BigDecimal requireNonNegative(BigDecimal value, String field) {
        if (value == null) {
            throw new InvalidInvoiceException(field + " is required");
        }
        if (value.compareTo(BigDecimal.ZERO) < 0) {
            throw new InvalidInvoiceException(field + " cannot be negative");
        }
        return value;
    }

    private BigDecimal requirePositive(BigDecimal value, String field) {
        if (value == null) {
            throw new InvalidInvoiceException(field + " is required");
        }
        if (value.compareTo(BigDecimal.ZERO) <= 0) {
            throw new InvalidInvoiceException(field + " must be greater than zero");
        }
        return value;
    }

    private boolean hasChanged(BigDecimal current, BigDecimal updated) {
        if (current == null) {
            return updated != null;
        }
        return updated == null || current.compareTo(updated) != 0;
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    /** Vencimiento informado por el documento (o de antes de V19 y posterior a la emisión). */
    private static boolean keepsDocumentDueDate(Invoice existing) {
        if (existing.getDueDate() == null) {
            return false;
        }
        if (existing.getDueDateSource() != null) {
            return "DOCUMENTO".equals(existing.getDueDateSource());
        }
        return existing.getDate() != null && existing.getDueDate().isAfter(existing.getDate());
    }
}
