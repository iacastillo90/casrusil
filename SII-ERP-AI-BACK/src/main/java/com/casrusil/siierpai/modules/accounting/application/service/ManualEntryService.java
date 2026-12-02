package com.casrusil.siierpai.modules.accounting.application.service;

import com.casrusil.siierpai.modules.accounting.domain.model.Account;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.model.EntryType;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountRepository;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.accounting.domain.service.AccountingEntryService;
import com.casrusil.siierpai.modules.accounting.domain.service.PeriodClosingService;
import com.casrusil.siierpai.shared.domain.exception.ResourceNotFoundException;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Asientos manuales: crear, editar mientras el período esté abierto y reversar.
 *
 * <ul>
 * <li>Cuadrado obligatorio (debe = haber), al menos dos líneas, cada línea a un
 * solo lado y con monto positivo, cuentas existentes y activas de la
 * empresa.</li>
 * <li>Solo se editan asientos manuales vigentes (no reversados) cuyo período
 * original y nuevo estén abiertos.</li>
 * <li>Reversar no borra: crea un asiento espejo (tipo ADJUSTMENT, referencia
 * REVERSAL → id original) y marca el original como REVERSED.</li>
 * </ul>
 * Errores: 400 si el asiento es inválido, 404 si no existe en la empresa, 409 si
 * el período está cerrado o el asiento no admite la operación.
 */
@Service
public class ManualEntryService {

    public static final String REFERENCE_MANUAL = "MANUAL";
    public static final String REFERENCE_REVERSAL = "REVERSAL";
    public static final String STATUS_POSTED = "POSTED";
    public static final String STATUS_REVERSED = "REVERSED";

    private final AccountingEntryRepository entryRepository;
    private final AccountRepository accountRepository;
    private final AccountingEntryService accountingEntryService;
    private final PeriodClosingService periodClosingService;

    public ManualEntryService(AccountingEntryRepository entryRepository, AccountRepository accountRepository,
            AccountingEntryService accountingEntryService, PeriodClosingService periodClosingService) {
        this.entryRepository = entryRepository;
        this.accountRepository = accountRepository;
        this.accountingEntryService = accountingEntryService;
        this.periodClosingService = periodClosingService;
    }

    public record LineCommand(String accountCode, BigDecimal debit, BigDecimal credit) {
    }

    public record EntryCommand(LocalDate date, String description, List<LineCommand> lines) {
    }

    @Transactional
    public AccountingEntry create(CompanyId companyId, EntryCommand command) {
        validate(companyId, command);
        requireOpen(companyId, command.date());
        AccountingEntry entry = new AccountingEntry(null, companyId, command.date(), command.description().trim(),
                null, REFERENCE_MANUAL, null, null, null, null, STATUS_POSTED, toLines(companyId, command),
                EntryType.NORMAL, null);
        accountingEntryService.recordEntry(entry);
        return entry;
    }

    @Transactional
    public AccountingEntry update(CompanyId companyId, UUID entryId, EntryCommand command) {
        AccountingEntry existing = find(companyId, entryId);
        if (!REFERENCE_MANUAL.equals(existing.getReferenceType())) {
            throw new IllegalStateException(
                    "Solo se editan asientos manuales; los automáticos se corrigen con el documento (p. ej. nota de crédito) o con un asiento manual de ajuste");
        }
        if (STATUS_REVERSED.equals(existing.getStatus())) {
            throw new IllegalStateException("El asiento está reversado y no se puede editar");
        }
        validate(companyId, command);
        requireOpen(companyId, existing.getEntryDate());
        requireOpen(companyId, command.date());
        AccountingEntry updated = new AccountingEntry(existing.getId(), companyId, command.date(),
                command.description().trim(), null, REFERENCE_MANUAL, null, null, null, null, STATUS_POSTED,
                toLines(companyId, command), EntryType.NORMAL, null);
        accountingEntryService.recordEntry(updated);
        return updated;
    }

    @Transactional
    public AccountingEntry reverse(CompanyId companyId, UUID entryId, LocalDate reversalDate) {
        AccountingEntry original = find(companyId, entryId);
        if (!REFERENCE_MANUAL.equals(original.getReferenceType())) {
            throw new IllegalStateException(
                    "Solo se reversan asientos manuales; un documento se anula con su nota de crédito");
        }
        if (STATUS_REVERSED.equals(original.getStatus())) {
            throw new IllegalStateException("El asiento ya fue reversado");
        }
        LocalDate date = reversalDate != null ? reversalDate : original.getEntryDate();
        requireOpen(companyId, date);

        List<AccountingEntryLine> mirrored = original.getLines().stream()
                .map(l -> new AccountingEntryLine(l.accountCode(), l.accountName(), l.credit(), l.debit()))
                .toList();
        AccountingEntry reversal = new AccountingEntry(null, companyId, date,
                truncate("Reversa: " + original.getDescription()), original.getId().toString(), REFERENCE_REVERSAL,
                null, null, null, null, STATUS_POSTED, mirrored, EntryType.ADJUSTMENT, null);
        accountingEntryService.recordEntry(reversal);
        entryRepository.save(original.withStatus(STATUS_REVERSED));
        return reversal;
    }

    public AccountingEntry find(CompanyId companyId, UUID entryId) {
        return entryRepository.findById(companyId, entryId)
                .orElseThrow(() -> new ResourceNotFoundException("Asiento " + entryId + " no existe"));
    }

    private void validate(CompanyId companyId, EntryCommand command) {
        if (command == null || command.date() == null) {
            throw new IllegalArgumentException("La fecha del asiento es obligatoria");
        }
        if (command.description() == null || command.description().isBlank()) {
            throw new IllegalArgumentException("La glosa del asiento es obligatoria");
        }
        if (command.lines() == null || command.lines().size() < 2) {
            throw new IllegalArgumentException("Un asiento necesita al menos dos líneas");
        }
        BigDecimal debit = BigDecimal.ZERO;
        BigDecimal credit = BigDecimal.ZERO;
        for (int i = 0; i < command.lines().size(); i++) {
            LineCommand line = command.lines().get(i);
            int n = i + 1;
            if (line == null || line.accountCode() == null || line.accountCode().isBlank()) {
                throw new IllegalArgumentException("Línea " + n + ": falta la cuenta");
            }
            BigDecimal d = line.debit() == null ? BigDecimal.ZERO : line.debit();
            BigDecimal c = line.credit() == null ? BigDecimal.ZERO : line.credit();
            if (d.signum() < 0 || c.signum() < 0) {
                throw new IllegalArgumentException("Línea " + n + ": los montos no pueden ser negativos");
            }
            if ((d.signum() > 0) == (c.signum() > 0)) {
                throw new IllegalArgumentException("Línea " + n + ": debe ir al debe o al haber, no a ambos ni a ninguno");
            }
            Account account = accountRepository.findByCode(companyId, line.accountCode().trim())
                    .orElseThrow(() -> new IllegalArgumentException(
                            "Línea " + n + ": la cuenta " + line.accountCode() + " no existe"));
            if (!account.isActive()) {
                throw new IllegalArgumentException("Línea " + n + ": la cuenta " + line.accountCode() + " está inactiva");
            }
            debit = debit.add(d);
            credit = credit.add(c);
        }
        if (debit.compareTo(credit) != 0) {
            throw new IllegalArgumentException("El asiento no cuadra: debe " + debit.toPlainString() + " ≠ haber "
                    + credit.toPlainString());
        }
    }

    private List<AccountingEntryLine> toLines(CompanyId companyId, EntryCommand command) {
        List<AccountingEntryLine> lines = new ArrayList<>();
        for (LineCommand line : command.lines()) {
            String code = line.accountCode().trim();
            String name = accountRepository.findByCode(companyId, code).map(Account::getName).orElse(code);
            lines.add(new AccountingEntryLine(code, name, line.debit(), line.credit()));
        }
        return lines;
    }

    private void requireOpen(CompanyId companyId, LocalDate date) {
        periodClosingService.validatePeriodOpen(companyId, YearMonth.from(date));
    }

    private static String truncate(String value) {
        return value.length() <= 255 ? value : value.substring(0, 255);
    }
}
