package com.casrusil.siierpai.modules.accounting.application.service;

import com.casrusil.siierpai.modules.accounting.domain.dto.PartnerMovementDTO;
import com.casrusil.siierpai.modules.accounting.domain.dto.PartnerSummaryDTO;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountConstants;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.model.EntryType;
import com.casrusil.siierpai.modules.accounting.domain.model.PartnerType;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Cuentas corrientes de clientes y proveedores, calculadas desde los asientos.
 *
 * <p>Fuente: las líneas de los asientos en Clientes (1105xx) y Proveedores
 * (2101xx), agrupadas por el RUT de la contraparte del asiento. Un documento
 * sin asiento (p. ej. una factura emitida que el SII aún no acepta) no entra:
 * la página dice "calculados desde los asientos" y así es (B26).</p>
 *
 * <p>Saldo: clientes = debe − haber; proveedores = haber − debe. Los abonos
 * (asientos sin documento de origen, p. ej. un pago) se aplican primero a los
 * documentos más antiguos (FIFO) para saber cuánto queda vencido.</p>
 *
 * <p>Vencimiento (B7): el del documento si es posterior a la emisión (p. ej.
 * {@code FchVenc} del DTE). Si el documento no trae vencimiento propio, la emisión
 * más el plazo de pago configurado (por omisión el legal de 30 días corridos, Ley
 * 19.983 modificada por la Ley 21.131). La regla vive en {@link InvoiceDueDatePolicy}
 * y es la misma que usa la tesorería.</p>
 */
@Service
public class PartnerLedgerService {

    /** Plazo legal máximo de pago de una factura (Ley 21.131), en días corridos. */
    public static final int LEGAL_PAYMENT_TERM_DAYS = InvoiceDueDatePolicy.LEGAL_PAYMENT_TERM_DAYS;
    public static final String DUE_SOURCE_DOCUMENT = InvoiceDueDatePolicy.SOURCE_DOCUMENT;
    public static final String DUE_SOURCE_LEGAL = InvoiceDueDatePolicy.SOURCE_PAYMENT_TERM;

    private static final Set<String> CUSTOMER_ACCOUNT_PREFIXES = Set.of("1105", "1.1.05");
    private static final Set<String> SUPPLIER_ACCOUNT_PREFIXES = Set.of("2101", "2.1.01");

    private final AccountingEntryRepository entryRepository;
    private final InvoiceRepository invoiceRepository;
    private final Clock clock;
    private final InvoiceDueDatePolicy dueDatePolicy;

    @org.springframework.beans.factory.annotation.Autowired
    public PartnerLedgerService(AccountingEntryRepository entryRepository, InvoiceRepository invoiceRepository,
            InvoiceDueDatePolicy dueDatePolicy) {
        this(entryRepository, invoiceRepository, Clock.systemDefaultZone(), dueDatePolicy);
    }

    PartnerLedgerService(AccountingEntryRepository entryRepository, InvoiceRepository invoiceRepository,
            Clock clock) {
        this(entryRepository, invoiceRepository, clock, InvoiceDueDatePolicy.legal());
    }

    PartnerLedgerService(AccountingEntryRepository entryRepository, InvoiceRepository invoiceRepository,
            Clock clock, InvoiceDueDatePolicy dueDatePolicy) {
        this.entryRepository = entryRepository;
        this.invoiceRepository = invoiceRepository;
        this.clock = clock;
        this.dueDatePolicy = dueDatePolicy;
    }

    /** Clientes y proveedores con saldo, primero clientes. */
    public List<PartnerSummaryDTO> getSummaries(CompanyId companyId) {
        Ledger ledger = load(companyId);
        List<PartnerSummaryDTO> all = new ArrayList<>(summaries(ledger, PartnerType.CUSTOMER));
        all.addAll(summaries(ledger, PartnerType.SUPPLIER));
        return all;
    }

    public List<PartnerSummaryDTO> getSummaries(CompanyId companyId, PartnerType type) {
        if (type == null) {
            return getSummaries(companyId);
        }
        return summaries(load(companyId), type);
    }

    /** Movimientos de una contraparte (como cliente y como proveedor), con saldo acumulado. */
    public List<PartnerMovementDTO> getMovements(CompanyId companyId, String rut) {
        Ledger ledger = load(companyId);
        List<PartnerMovementDTO> result = new ArrayList<>();
        for (PartnerType type : PartnerType.values()) {
            List<Movement> movements = ledger.movements(type).getOrDefault(normalizeRut(rut), List.of());
            BigDecimal balance = BigDecimal.ZERO;
            for (Movement m : movements) {
                balance = balance.add(m.amount());
                result.add(new PartnerMovementDTO(
                        m.entryId().toString(),
                        m.date(),
                        m.description(),
                        m.amount(),
                        balance,
                        m.isDocument() ? status(m, ledger.today()) : "ABONO",
                        null,
                        type.name(),
                        m.dueDate(),
                        m.dueDateSource()));
            }
        }
        return result;
    }

    // ------------------------------------------------------------------

    private List<PartnerSummaryDTO> summaries(Ledger ledger, PartnerType type) {
        LocalDate today = ledger.today();
        List<PartnerSummaryDTO> out = new ArrayList<>();
        for (Map.Entry<String, List<Movement>> e : ledger.movements(type).entrySet()) {
            List<Movement> movements = e.getValue();
            BigDecimal balance = movements.stream().map(Movement::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
            if (balance.signum() == 0) {
                continue;
            }
            List<Open> open = openDocuments(movements);
            BigDecimal overdue = open.stream()
                    .filter(o -> o.doc().dueDate() != null && o.doc().dueDate().isBefore(today))
                    .map(Open::remaining)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            LocalDate nextDue = open.stream()
                    .map(o -> o.doc().dueDate())
                    .filter(d -> d != null && !d.isBefore(today))
                    .min(Comparator.naturalOrder())
                    .orElse(null);
            LocalDate lastMovement = movements.stream().map(Movement::date).max(Comparator.naturalOrder())
                    .orElse(null);
            String name = movements.stream().map(Movement::partnerName).filter(n -> n != null && !n.isBlank())
                    .findFirst().orElse("Sin nombre");
            out.add(new PartnerSummaryDTO(e.getKey(), name, balance, overdue, open.size(), lastMovement,
                    type.name(), nextDue));
        }
        out.sort(Comparator.comparing(PartnerSummaryDTO::totalDebt).reversed());
        return out;
    }

    private record Open(Movement doc, BigDecimal remaining) {
    }

    /**
     * Documentos con saldo pendiente: los abonos (y notas de crédito) se aplican a los
     * documentos más antiguos primero.
     */
    private static List<Open> openDocuments(List<Movement> movements) {
        // 1) Pagos registrados contra una factura (referenceType PAYMENT): rebajan esa factura.
        Map<UUID, BigDecimal> targeted = new java.util.HashMap<>();
        BigDecimal credits = BigDecimal.ZERO;
        for (Movement m : movements) {
            if (m.amount().signum() >= 0) {
                continue;
            }
            if (m.appliesTo() != null) {
                targeted.merge(m.appliesTo(), m.amount().negate(), BigDecimal::add);
            } else {
                credits = credits.add(m.amount().negate());
            }
        }
        // 2) El resto de los abonos (y lo pagado de más sobre una factura) va FIFO.
        List<Open> open = new ArrayList<>();
        for (Movement m : movements) { // ya vienen ordenados por fecha
            if (m.amount().signum() <= 0) {
                continue;
            }
            BigDecimal remaining = m.amount();
            if (m.invoiceId() != null && targeted.containsKey(m.invoiceId())) {
                BigDecimal own = targeted.remove(m.invoiceId()).min(remaining);
                remaining = remaining.subtract(own);
            }
            open.add(new Open(m, remaining));
        }
        credits = credits.add(targeted.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add));
        List<Open> result = new ArrayList<>();
        for (Open o : open) {
            BigDecimal applied = credits.min(o.remaining());
            credits = credits.subtract(applied);
            BigDecimal remaining = o.remaining().subtract(applied);
            if (remaining.signum() > 0) {
                result.add(new Open(o.doc(), remaining));
            }
        }
        return result;
    }

    private static String status(Movement m, LocalDate today) {
        if (m.dueDate() != null && m.dueDate().isBefore(today)) {
            return "VENCIDO";
        }
        return "AL DIA";
    }

    private record Movement(UUID entryId, LocalDate date, String description, BigDecimal amount,
            String partnerName, boolean isDocument, LocalDate dueDate, String dueDateSource,
            UUID invoiceId, UUID appliesTo) {
    }

    private record Ledger(LocalDate today, Map<String, List<Movement>> customers,
            Map<String, List<Movement>> suppliers) {
        Map<String, List<Movement>> movements(PartnerType type) {
            return type == PartnerType.CUSTOMER ? customers : suppliers;
        }
    }

    private Ledger load(CompanyId companyId) {
        List<AccountingEntry> entries = entryRepository.findByCompanyId(companyId).stream()
                .filter(e -> e.getType() != EntryType.CLOSING)
                .filter(e -> e.getTaxPayerId() != null && !e.getTaxPayerId().isBlank())
                .sorted(Comparator.comparing(AccountingEntry::getEntryDate))
                .toList();

        Map<UUID, Invoice> invoices = invoiceRepository.findByCompanyId(companyId).stream()
                .filter(i -> i.getId() != null)
                .collect(Collectors.toMap(Invoice::getId, Function.identity(), (a, b) -> a));

        Map<String, List<Movement>> customers = new LinkedHashMap<>();
        Map<String, List<Movement>> suppliers = new LinkedHashMap<>();

        for (AccountingEntry entry : entries) {
            BigDecimal customerAmount = BigDecimal.ZERO;
            BigDecimal supplierAmount = BigDecimal.ZERO;
            for (AccountingEntryLine line : entry.getLines()) {
                BigDecimal debit = line.debit() == null ? BigDecimal.ZERO : line.debit();
                BigDecimal credit = line.credit() == null ? BigDecimal.ZERO : line.credit();
                if (startsWithAny(line.accountCode(), CUSTOMER_ACCOUNT_PREFIXES)) {
                    customerAmount = customerAmount.add(debit).subtract(credit);
                } else if (startsWithAny(line.accountCode(), SUPPLIER_ACCOUNT_PREFIXES)
                        // Facturas por recibir (210110) no es cuenta corriente: es mercadería
                        // recibida sin factura; la deuda documentada nace con la factura.
                        && !AccountConstants.FACTURAS_POR_RECIBIR.equals(line.accountCode())) {
                    supplierAmount = supplierAmount.add(credit).subtract(debit);
                }
            }
            Invoice invoice = entry.getSourceDocumentId() == null ? null : invoices.get(entry.getSourceDocumentId());
            String rut = normalizeRut(entry.getTaxPayerId());
            if (customerAmount.signum() != 0) {
                customers.computeIfAbsent(rut, k -> new ArrayList<>()).add(movement(entry, invoice, customerAmount));
            }
            if (supplierAmount.signum() != 0) {
                suppliers.computeIfAbsent(rut, k -> new ArrayList<>()).add(movement(entry, invoice, supplierAmount));
            }
        }
        return new Ledger(LocalDate.now(clock), customers, suppliers);
    }

    private Movement movement(AccountingEntry entry, Invoice invoice, BigDecimal amount) {
        boolean isDocument = invoice != null && amount.signum() > 0;
        LocalDate dueDate = null;
        String dueSource = null;
        if (isDocument) {
            InvoiceDueDatePolicy.DueDate due = dueDatePolicy.resolve(invoice, entry.getEntryDate());
            if (due != null) {
                dueDate = due.date();
                dueSource = due.source();
            }
        }
        String description = invoice != null && invoice.getType() != null
                ? invoice.getType().getDescription() + " #" + invoice.getFolio()
                : entry.getDescription();
        // Un pago registrado (PartnerPaymentService) referencia su factura.
        UUID appliesTo = null;
        if (PartnerPaymentService.REFERENCE_TYPE.equals(entry.getReferenceType()) && entry.getReferenceId() != null) {
            try {
                appliesTo = UUID.fromString(entry.getReferenceId());
            } catch (IllegalArgumentException ignored) {
                // referencia no es un id de factura: se aplica FIFO
            }
        }
        return new Movement(entry.getId(), entry.getEntryDate(), description, amount, entry.getTaxPayerName(),
                isDocument, dueDate, dueSource, isDocument ? invoice.getId() : null, appliesTo);
    }

    private static boolean startsWithAny(String code, Set<String> prefixes) {
        if (code == null) {
            return false;
        }
        for (String p : prefixes) {
            if (code.startsWith(p)) {
                return true;
            }
        }
        return false;
    }

    /** RUT sin puntos y en mayúsculas, para agrupar "76.123.456-7" con "76123456-7". */
    static String normalizeRut(String rut) {
        return rut == null ? "" : rut.replace(".", "").replace(" ", "").trim().toUpperCase();
    }
}
