package com.casrusil.siierpai.modules.accounting.application.service;

import com.casrusil.siierpai.modules.accounting.domain.model.Account;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountConstants;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.model.EntryType;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountRepository;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.accounting.domain.service.AccountingEntryService;
import com.casrusil.siierpai.modules.accounting.domain.service.PeriodClosingService;
import com.casrusil.siierpai.shared.domain.exception.ConflictException;
import com.casrusil.siierpai.shared.domain.exception.ErrorCodes;
import com.casrusil.siierpai.shared.domain.exception.ResourceNotFoundException;
import com.casrusil.siierpai.shared.domain.exception.UnprocessableEntityException;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.util.ClpFormat;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Reclasificación asistida de las cuentas transitorias 4299 Ingresos por clasificar y
 * 5299 Gastos por clasificar.
 *
 * <h2>Qué está pendiente</h2>
 * Cada asiento vigente con saldo en su lado natural en una de esas cuentas (haber en
 * 4299, debe en 5299) es un movimiento pendiente. Lo pendiente es ese monto menos lo
 * ya reclasificado con asientos {@value #REFERENCE_RECLASSIFICATION} vigentes que lo
 * referencian ({@code referenceId} = id del asiento de origen). No cuentan: asientos
 * reversados, reversas, asientos de cierre ni las propias reclasificaciones.
 *
 * <h2>El asiento</h2>
 * <ul>
 * <li>4299: D 4299 / H cuenta destino, por el monto.</li>
 * <li>5299: D cuenta destino / H 5299, por el monto.</li>
 * </ul>
 * Partida doble, tipo ADJUSTMENT, con la contraparte y el documento del origen. La
 * fecha es la del asiento de origen salvo que el contador elija otra; si cae en un
 * período cerrado se rechaza ({@link ErrorCodes#RECLASSIFICATION_PERIOD_CLOSED}).
 * La reclasificación parcial se permite (monto menor que lo pendiente).
 *
 * <p>Reversar una reclasificación crea el asiento espejo (REVERSAL) y la marca
 * REVERSED, como los asientos manuales; el movimiento vuelve a quedar pendiente.</p>
 *
 * <p>La empresa la entrega el controlador desde {@code CompanyContext}: todas las
 * búsquedas son por empresa, así que un id de otra empresa responde 404.</p>
 */
@Service
public class ReclassificationService {

    public static final String REFERENCE_RECLASSIFICATION = "RECLASSIFICATION";

    /** Cuentas transitorias que se reclasifican, en el orden en que se listan. */
    public static final List<String> TRANSITORY_ACCOUNTS = List.of(
            AccountConstants.INGRESOS_POR_CLASIFICAR, AccountConstants.GASTOS_POR_CLASIFICAR);

    /** Cuentas que no pueden ser destino (no tiene sentido mover a otra "por clasificar"). */
    private static final Set<String> FORBIDDEN_TARGETS = Set.of(AccountConstants.INGRESOS_POR_CLASIFICAR,
            AccountConstants.GASTOS_POR_CLASIFICAR, AccountConstants.EXISTENCIAS_POR_CLASIFICAR);

    private final AccountingEntryRepository entryRepository;
    private final AccountRepository accountRepository;
    private final AccountingEntryService accountingEntryService;
    private final PeriodClosingService periodClosingService;

    public ReclassificationService(AccountingEntryRepository entryRepository, AccountRepository accountRepository,
            AccountingEntryService accountingEntryService, PeriodClosingService periodClosingService) {
        this.entryRepository = entryRepository;
        this.accountRepository = accountRepository;
        this.accountingEntryService = accountingEntryService;
        this.periodClosingService = periodClosingService;
    }

    /** Un movimiento pendiente de reclasificar. */
    public record PendingItem(
            UUID entryId,
            LocalDate date,
            String description,
            String accountCode,
            String referenceType,
            String taxPayerId,
            String taxPayerName,
            String documentType,
            String documentNumber,
            BigDecimal originalAmount,
            BigDecimal reclassifiedAmount,
            BigDecimal pendingAmount,
            boolean periodClosed) {
    }

    /**
     * Resumen de una cuenta transitoria: saldo contable en su lado natural (incluye
     * movimientos ajenos a este flujo, p. ej. asientos manuales que ya la rebajaron),
     * total pendiente y el detalle.
     */
    public record PendingAccount(
            String accountCode,
            String accountName,
            BigDecimal balance,
            BigDecimal pendingTotal,
            List<PendingItem> items) {
    }

    public record ReclassifyCommand(
            UUID sourceEntryId,
            String sourceAccountCode,
            String targetAccountCode,
            BigDecimal amount,
            LocalDate date,
            String description) {
    }

    // ------------------------------------------------------------------ consultas

    @Transactional(readOnly = true)
    public List<PendingAccount> listPending(CompanyId companyId, String accountCode) {
        List<String> codes = accountCode == null || accountCode.isBlank() ? TRANSITORY_ACCOUNTS
                : List.of(requireTransitory(accountCode.trim()));
        List<PendingAccount> result = new ArrayList<>();
        for (String code : codes) {
            result.add(pendingFor(companyId, code));
        }
        return result;
    }

    private PendingAccount pendingFor(CompanyId companyId, String code) {
        List<AccountingEntry> entries = entryRepository.findByAccountCode(companyId, code);
        Map<String, BigDecimal> reclassifiedBySource = new HashMap<>();
        BigDecimal balance = BigDecimal.ZERO;
        for (AccountingEntry e : entries) {
            balance = balance.add(naturalAmount(e, code));
            if (isActiveReclassification(e)) {
                // Una reclasificación rebaja la cuenta: su monto en el lado natural es negativo.
                reclassifiedBySource.merge(e.getReferenceId(), naturalAmount(e, code).negate(), BigDecimal::add);
            }
        }

        Map<YearMonth, Boolean> closedCache = new HashMap<>();
        List<PendingItem> items = new ArrayList<>();
        for (AccountingEntry e : entries) {
            if (!isPendingSource(e)) {
                continue;
            }
            BigDecimal original = naturalAmount(e, code);
            if (original.signum() <= 0) {
                continue;
            }
            BigDecimal done = reclassifiedBySource.getOrDefault(e.getId().toString(), BigDecimal.ZERO);
            BigDecimal pending = original.subtract(done);
            if (pending.signum() <= 0) {
                continue;
            }
            boolean closed = closedCache.computeIfAbsent(YearMonth.from(e.getEntryDate()),
                    ym -> periodClosingService.isPeriodClosed(companyId, ym));
            items.add(new PendingItem(e.getId(), e.getEntryDate(), e.getDescription(), code, e.getReferenceType(),
                    e.getTaxPayerId(), e.getTaxPayerName(), e.getDocumentType(), e.getDocumentNumber(), original,
                    done, pending, closed));
        }
        items.sort(Comparator.comparing(PendingItem::date).thenComparing(i -> i.entryId().toString()));
        BigDecimal pendingTotal = items.stream().map(PendingItem::pendingAmount).reduce(BigDecimal.ZERO,
                BigDecimal::add);
        String name = accountRepository.findByCode(companyId, code).map(Account::getName).orElse(code);
        return new PendingAccount(code, name, balance, pendingTotal, items);
    }

    // ------------------------------------------------------------------ reclasificar

    @Transactional
    public AccountingEntry reclassify(CompanyId companyId, ReclassifyCommand command) {
        if (command == null || command.sourceEntryId() == null) {
            throw new IllegalArgumentException("Indica el movimiento que se reclasifica (sourceEntryId).");
        }
        if (command.targetAccountCode() == null || command.targetAccountCode().isBlank()) {
            throw new UnprocessableEntityException("Elige la cuenta destino de la reclasificación.")
                    .withErrorCode(ErrorCodes.RECLASSIFICATION_INVALID_TARGET);
        }
        AccountingEntry source = entryRepository.findById(companyId, command.sourceEntryId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "El asiento " + command.sourceEntryId() + " no existe en la empresa."));

        String sourceCode = resolveSourceAccount(companyId, source, command.sourceAccountCode());
        PendingItem item = pendingFor(companyId, sourceCode).items().stream()
                .filter(i -> i.entryId().equals(source.getId()))
                .findFirst()
                .orElseThrow(() -> new ConflictException(ErrorCodes.RECLASSIFICATION_NOT_PENDING,
                        "El movimiento no tiene saldo pendiente en la cuenta " + sourceCode + "."));

        BigDecimal amount = command.amount() == null ? item.pendingAmount() : command.amount();
        if (amount.signum() <= 0) {
            throw new UnprocessableEntityException("El monto a reclasificar debe ser mayor que cero.")
                    .withErrorCode(ErrorCodes.RECLASSIFICATION_INVALID_AMOUNT);
        }
        if (amount.compareTo(item.pendingAmount()) > 0) {
            throw new UnprocessableEntityException("El monto " + ClpFormat.format(amount)
                    + " supera lo pendiente del movimiento (" + ClpFormat.format(item.pendingAmount()) + ").")
                    .withErrorCode(ErrorCodes.RECLASSIFICATION_EXCEEDS_PENDING);
        }

        Account target = requireTarget(companyId, command.targetAccountCode().trim());
        LocalDate date = command.date() != null ? command.date() : source.getEntryDate();
        requireOpen(companyId, date);

        Account transitory = accountRepository.findByCode(companyId, sourceCode).orElseThrow();
        List<AccountingEntryLine> lines = AccountConstants.INGRESOS_POR_CLASIFICAR.equals(sourceCode)
                ? List.of(AccountingEntryLine.debit(sourceCode, transitory.getName(), amount),
                        AccountingEntryLine.credit(target.getCode(), target.getName(), amount))
                : List.of(AccountingEntryLine.debit(target.getCode(), target.getName(), amount),
                        AccountingEntryLine.credit(sourceCode, transitory.getName(), amount));

        String description = command.description() != null && !command.description().isBlank()
                ? command.description().trim()
                : "Reclasificación " + sourceCode + " → " + target.getCode() + ": " + source.getDescription();
        AccountingEntry entry = new AccountingEntry(null, companyId, date, truncate(description),
                source.getId().toString(), REFERENCE_RECLASSIFICATION, source.getTaxPayerId(),
                source.getTaxPayerName(), source.getDocumentType(), source.getDocumentNumber(),
                ManualEntryService.STATUS_POSTED, lines, EntryType.ADJUSTMENT, null);
        accountingEntryService.recordEntry(entry);
        return entry;
    }

    /** Deshace una reclasificación: asiento espejo y la original queda REVERSED. */
    @Transactional
    public AccountingEntry reverse(CompanyId companyId, UUID reclassificationId, LocalDate reversalDate) {
        AccountingEntry original = entryRepository.findById(companyId, reclassificationId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "El asiento " + reclassificationId + " no existe en la empresa."));
        if (!REFERENCE_RECLASSIFICATION.equals(original.getReferenceType())) {
            throw new ConflictException(ErrorCodes.RECLASSIFICATION_NOT_REVERSIBLE,
                    "El asiento no es una reclasificación.");
        }
        if (ManualEntryService.STATUS_REVERSED.equals(original.getStatus())) {
            throw new ConflictException(ErrorCodes.RECLASSIFICATION_NOT_REVERSIBLE,
                    "La reclasificación ya fue reversada.");
        }
        LocalDate date = reversalDate != null ? reversalDate : original.getEntryDate();
        requireOpen(companyId, date);
        List<AccountingEntryLine> mirrored = original.getLines().stream()
                .map(l -> new AccountingEntryLine(l.accountCode(), l.accountName(), l.credit(), l.debit()))
                .toList();
        AccountingEntry reversal = new AccountingEntry(null, companyId, date,
                truncate("Reversa: " + original.getDescription()), original.getId().toString(),
                ManualEntryService.REFERENCE_REVERSAL, original.getTaxPayerId(), original.getTaxPayerName(),
                original.getDocumentType(), original.getDocumentNumber(), ManualEntryService.STATUS_POSTED, mirrored,
                EntryType.ADJUSTMENT, null);
        accountingEntryService.recordEntry(reversal);
        entryRepository.save(original.withStatus(ManualEntryService.STATUS_REVERSED));
        return reversal;
    }

    // ------------------------------------------------------------------ apoyo

    private String resolveSourceAccount(CompanyId companyId, AccountingEntry source, String requested) {
        if (requested != null && !requested.isBlank()) {
            String code = requireTransitory(requested.trim());
            if (source.getLines().stream().noneMatch(l -> code.equals(l.accountCode()))) {
                throw new ConflictException(ErrorCodes.RECLASSIFICATION_NOT_PENDING,
                        "El movimiento no tiene líneas en la cuenta " + code + ".");
            }
            return code;
        }
        Map<String, BigDecimal> candidates = new LinkedHashMap<>();
        for (String code : TRANSITORY_ACCOUNTS) {
            BigDecimal natural = naturalAmount(source, code);
            if (natural.signum() > 0) {
                candidates.put(code, natural);
            }
        }
        if (candidates.isEmpty()) {
            throw new ConflictException(ErrorCodes.RECLASSIFICATION_NOT_PENDING,
                    "El movimiento no tiene saldo en Ingresos (4299) ni Gastos (5299) por clasificar.");
        }
        if (candidates.size() > 1) {
            throw new IllegalArgumentException(
                    "El movimiento tiene saldo en 4299 y en 5299: indica cuál reclasificar (sourceAccountCode).");
        }
        return candidates.keySet().iterator().next();
    }

    private Account requireTarget(CompanyId companyId, String code) {
        if (FORBIDDEN_TARGETS.contains(code)) {
            throw new UnprocessableEntityException(
                    "La cuenta destino no puede ser otra cuenta por clasificar (" + code + ").")
                    .withErrorCode(ErrorCodes.RECLASSIFICATION_INVALID_TARGET);
        }
        Account account = accountRepository.findByCode(companyId, code)
                .orElseThrow(() -> new UnprocessableEntityException(
                        "La cuenta destino " + code + " no existe en el plan de cuentas de la empresa.")
                        .withErrorCode(ErrorCodes.RECLASSIFICATION_INVALID_TARGET));
        if (!account.isActive()) {
            throw new UnprocessableEntityException("La cuenta destino " + code + " está inactiva.")
                    .withErrorCode(ErrorCodes.RECLASSIFICATION_INVALID_TARGET);
        }
        return account;
    }

    private static String requireTransitory(String code) {
        if (!TRANSITORY_ACCOUNTS.contains(code)) {
            throw new IllegalArgumentException(
                    "Solo se reclasifican las cuentas 4299 (Ingresos por clasificar) y 5299 (Gastos por clasificar).");
        }
        return code;
    }

    private void requireOpen(CompanyId companyId, LocalDate date) {
        YearMonth period = YearMonth.from(date);
        if (periodClosingService.isPeriodClosed(companyId, period)) {
            throw new ConflictException(ErrorCodes.RECLASSIFICATION_PERIOD_CLOSED,
                    "El período " + String.format("%02d-%d", period.getMonthValue(), period.getYear())
                            + " está cerrado: elige una fecha de un período abierto.");
        }
    }

    /** Monto del asiento en el lado natural de la cuenta (haber en 4299, debe en 5299). */
    private static BigDecimal naturalAmount(AccountingEntry entry, String code) {
        BigDecimal sum = BigDecimal.ZERO;
        boolean creditNature = AccountConstants.INGRESOS_POR_CLASIFICAR.equals(code);
        for (AccountingEntryLine line : entry.getLines()) {
            if (code.equals(line.accountCode())) {
                sum = creditNature ? sum.add(line.credit()).subtract(line.debit())
                        : sum.add(line.debit()).subtract(line.credit());
            }
        }
        return sum;
    }

    private static boolean isActiveReclassification(AccountingEntry e) {
        return REFERENCE_RECLASSIFICATION.equals(e.getReferenceType())
                && !ManualEntryService.STATUS_REVERSED.equals(e.getStatus())
                && e.getReferenceId() != null;
    }

    private static boolean isPendingSource(AccountingEntry e) {
        return !REFERENCE_RECLASSIFICATION.equals(e.getReferenceType())
                && !ManualEntryService.REFERENCE_REVERSAL.equals(e.getReferenceType())
                && !ManualEntryService.STATUS_REVERSED.equals(e.getStatus())
                && e.getType() != EntryType.CLOSING;
    }

    private static String truncate(String value) {
        return value.length() <= 255 ? value : value.substring(0, 255);
    }
}
