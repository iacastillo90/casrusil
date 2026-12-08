package com.casrusil.siierpai.modules.period_close.application.service;

import com.casrusil.siierpai.modules.accounting.application.service.DocumentAccountingService;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountConstants;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.model.EntryType;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountRepository;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.accounting.domain.service.PeriodClosingService;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository;
import com.casrusil.siierpai.modules.period_close.domain.dto.PeriodAuditResponse;
import com.casrusil.siierpai.modules.period_close.domain.dto.PeriodCloseRequest;
import com.casrusil.siierpai.modules.period_close.domain.model.PeriodAuditLog;
import com.casrusil.siierpai.modules.period_close.domain.port.PeriodAuditLogRepositoryPort;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.domain.valueobject.UserId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Auditoría y cierre de período con datos reales (antes devolvía observaciones
 * fijas: "$50,000 on 15th", "#99432").
 *
 * <h2>Bloquean el cierre</h2>
 * <ul>
 * <li>Período ya cerrado.</li>
 * <li>Documentos del período que deberían tener asiento y no lo tienen.</li>
 * <li>Ventas emitidas enviadas al SII sin respuesta de aceptación (su IVA no
 * está en el F29 todavía).</li>
 * <li>Asientos descuadrados o con cuentas inexistentes o inactivas.</li>
 * </ul>
 * <h2>Advertencias (no bloquean)</h2>
 * <ul>
 * <li>Documentos de un tipo sin regla contable (43, 46…): registrar con asiento
 * manual.</li>
 * <li>Saldo en cuentas "por clasificar" (110399 existencias, 5299 gastos, 4299
 * ingresos), una advertencia por cuenta con el monto en pesos ("$500.000").</li>
 * <li>Conciliación bancaria: movimientos importados o sincronizados del período
 * que siguen sin conciliar (o que no hay movimientos para verificar).</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class PeriodCloseAuditorService implements PeriodCloseUseCase {

    /** Cuentas "por clasificar", en el orden de las advertencias, con su nombre. */
    private static final java.util.Map<String, String> TO_CLASSIFY = new java.util.LinkedHashMap<>();
    static {
        TO_CLASSIFY.put(AccountConstants.EXISTENCIAS_POR_CLASIFICAR, "Existencias por clasificar");
        TO_CLASSIFY.put(AccountConstants.GASTOS_POR_CLASIFICAR, "Gastos por clasificar");
        TO_CLASSIFY.put(AccountConstants.INGRESOS_POR_CLASIFICAR, "Ingresos por clasificar");
    }

    private final PeriodAuditLogRepositoryPort auditLogRepository;
    private final AiIntegrationService aiIntegrationService;
    private final AccountingEntryRepository accountingEntryRepository;
    private final AccountRepository accountRepository;
    private final InvoiceRepository invoiceRepository;
    private final PeriodClosingService periodClosingService;
    private final com.casrusil.siierpai.modules.bankingsync.domain.port.out.BankTransactionRepository
            bankTransactionRepository;

    record Findings(List<String> blocking, List<String> warnings) {
    }

    @Override
    @Transactional
    public PeriodAuditResponse auditPeriod(PeriodCloseRequest request, String companyId) {
        YearMonth period = toPeriod(request);
        Findings findings = inspect(CompanyId.fromString(companyId), period);

        String aiRecommendation = findings.blocking().isEmpty()
                ? "Sin observaciones bloqueantes."
                : aiIntegrationService.analyzeMismatches(findings.blocking(), companyId);

        PeriodAuditLog auditLog = PeriodAuditLog.builder()
                .id(auditLogRepository.findByPeriodAndCompanyId(period, companyId).map(PeriodAuditLog::getId)
                        .orElse(null))
                .companyId(companyId)
                .period(period)
                .auditDate(LocalDateTime.now())
                .issuesFound(findings.blocking())
                .isResolved(findings.blocking().isEmpty())
                .build();
        auditLogRepository.save(auditLog);

        return PeriodAuditResponse.builder()
                .period(period.toString())
                .issuesFound(findings.blocking())
                .warnings(findings.warnings())
                .readyToClose(findings.blocking().isEmpty())
                .aiRecommendation(aiRecommendation)
                .build();
    }

    @Override
    @Transactional
    public void executeClose(PeriodCloseRequest request, String companyId) {
        YearMonth period = toPeriod(request);
        auditLogRepository.findByPeriodAndCompanyId(period, companyId)
                .orElseThrow(() -> new IllegalStateException("Audita el período antes de cerrarlo"));
        // Se vuelve a auditar: los datos pudieron cambiar desde la última auditoría.
        CompanyId company = CompanyId.fromString(companyId);
        Findings findings = inspect(company, period);
        if (!findings.blocking().isEmpty()) {
            throw new IllegalStateException("No se puede cerrar " + period + ": "
                    + String.join(" | ", findings.blocking()));
        }
        UserId user = com.casrusil.siierpai.modules.accounting.application.support.CurrentActor.require();
        periodClosingService.closePeriod(company, period, user);
    }

    Findings inspect(CompanyId companyId, YearMonth period) {
        LocalDate start = period.atDay(1);
        LocalDate end = period.atEndOfMonth();
        List<String> blocking = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        if (periodClosingService.isPeriodClosed(companyId, period)) {
            blocking.add("El período " + period + " ya está cerrado.");
        }

        List<AccountingEntry> entries = accountingEntryRepository.findByCompanyIdAndEntryDateBetween(companyId,
                start, end);
        Set<UUID> accountedDocs = new HashSet<>();
        for (AccountingEntry entry : entries) {
            if (entry.getSourceDocumentId() != null) {
                accountedDocs.add(entry.getSourceDocumentId());
            }
        }
        // Un documento puede tener su asiento fuera del mes (p. ej. otra fecha): se
        // consulta por documento antes de reportarlo.
        List<Invoice> invoices = invoiceRepository.findByCompanyIdAndDateBetween(companyId, start, end);
        int missing = 0;
        List<String> missingRefs = new ArrayList<>();
        int pendingSii = 0;
        List<String> unsupported = new ArrayList<>();
        for (Invoice invoice : invoices) {
            String ref = docRef(invoice);
            if (DocumentAccountingService.isOwnEmission(invoice) && !DocumentAccountingService.expectsEntry(invoice)) {
                if (Invoice.DTE_STATUS_SENT.equals(invoice.getDteStatus())) {
                    pendingSii++;
                }
                continue;
            }
            if (!DocumentAccountingService.expectsEntry(invoice)) {
                int code = invoice.getType() != null ? invoice.getType().getCode() : -1;
                if (code != 52) {
                    unsupported.add(ref);
                }
                continue;
            }
            if (!accountedDocs.contains(invoice.getId())
                    && !accountingEntryRepository.existsBySourceDocument(companyId, invoice.getId())) {
                missing++;
                if (missingRefs.size() < 10) {
                    missingRefs.add(ref);
                }
            }
        }
        if (missing > 0) {
            blocking.add(missing + " documento(s) del período sin asiento contable: " + String.join(", ", missingRefs)
                    + (missing > missingRefs.size() ? "…" : ""));
        }
        if (pendingSii > 0) {
            blocking.add(pendingSii + " venta(s) emitida(s) enviadas al SII sin aceptación: su IVA aún no está en el F29.");
        }
        if (!unsupported.isEmpty()) {
            warnings.add("Documentos sin regla contable automática (regístralos con un asiento manual): "
                    + String.join(", ", unsupported.subList(0, Math.min(10, unsupported.size()))));
        }

        java.util.Map<String, BigDecimal> toClassify = new java.util.LinkedHashMap<>();
        for (AccountingEntry entry : entries) {
            if (entry.getType() == EntryType.CLOSING) {
                continue;
            }
            BigDecimal debit = BigDecimal.ZERO;
            BigDecimal credit = BigDecimal.ZERO;
            for (AccountingEntryLine line : entry.getLines()) {
                debit = debit.add(line.debit());
                credit = credit.add(line.credit());
                boolean usable = accountRepository.findByCode(companyId, line.accountCode())
                        .map(a -> a.isActive()).orElse(false);
                if (!usable) {
                    blocking.add("Asiento " + entry.getShortId() + " (" + entry.getEntryDate()
                            + ") usa la cuenta " + line.accountCode() + ", que no existe o está inactiva.");
                }
                if (TO_CLASSIFY.containsKey(line.accountCode())) {
                    // Saldo en su lado natural: los ingresos por el haber, el resto por el debe.
                    BigDecimal natural = AccountConstants.INGRESOS_POR_CLASIFICAR.equals(line.accountCode())
                            ? line.credit().subtract(line.debit())
                            : line.debit().subtract(line.credit());
                    toClassify.merge(line.accountCode(), natural, BigDecimal::add);
                }
            }
            if (debit.compareTo(credit) != 0) {
                blocking.add("Asiento " + entry.getShortId() + " (" + entry.getEntryDate() + ") descuadrado: debe "
                        + debit.toPlainString() + " ≠ haber " + credit.toPlainString() + ".");
            }
        }
        for (var account : TO_CLASSIFY.entrySet()) {
            BigDecimal balance = toClassify.getOrDefault(account.getKey(), BigDecimal.ZERO);
            if (balance.signum() != 0) {
                warnings.add("Hay " + clp(balance) + " en " + account.getValue() + " (" + account.getKey()
                        + "): reclasifica con un asiento manual según su naturaleza.");
            }
        }
        warnings.add(reconciliationWarning(companyId, start, end));
        return new Findings(blocking, warnings);
    }

    /** Pesos chilenos con separador de miles ("$500.000"). */
    static String clp(BigDecimal amount) {
        java.text.NumberFormat format = java.text.NumberFormat.getIntegerInstance(
                java.util.Locale.forLanguageTag("es-CL"));
        return "$" + format.format(amount.setScale(0, java.math.RoundingMode.HALF_UP));
    }

    /**
     * Conciliación bancaria del período, con los movimientos importados (cartola) o
     * sincronizados: cuántos quedan sin conciliar. Es advertencia, no bloquea.
     */
    private String reconciliationWarning(CompanyId companyId, LocalDate start, LocalDate end) {
        if (bankTransactionRepository == null) {
            return "Conciliación bancaria: no verificada (sin acceso a los movimientos bancarios).";
        }
        var inPeriod = bankTransactionRepository.findByCompanyId(companyId).stream()
                .filter(t -> t.getTransactionDate() != null)
                .filter(t -> {
                    LocalDate d = t.getTransactionDate().toLocalDate();
                    return !d.isBefore(start) && !d.isAfter(end);
                })
                .filter(t -> !"IGNORED".equals(t.getStatus()))
                .filter(t -> !t.isSimulated()) // los simulados no son movimientos reales
                .toList();
        if (inPeriod.isEmpty()) {
            return "Conciliación bancaria: no hay movimientos bancarios importados ni sincronizados en el "
                    + "período; no se pudo verificar.";
        }
        var pending = inPeriod.stream().filter(t -> !"RECONCILED".equals(t.getStatus())).toList();
        if (pending.isEmpty()) {
            return "Conciliación bancaria: los " + inPeriod.size() + " movimientos del período están conciliados.";
        }
        java.math.BigDecimal amount = pending.stream()
                .map(t -> t.getAmount() == null ? java.math.BigDecimal.ZERO : t.getAmount().abs())
                .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
        return "Conciliación bancaria: " + pending.size() + " de " + inPeriod.size()
                + " movimientos del período sin conciliar (por " + clp(amount) + ").";
    }

    private static String docRef(Invoice invoice) {
        String kind = invoice.getTransactionType() == TransactionType.PURCHASE ? "compra" : "venta";
        int code = invoice.getType() != null ? invoice.getType().getCode() : -1;
        return kind + " " + code + "-" + invoice.getFolio();
    }

    private static YearMonth toPeriod(PeriodCloseRequest request) {
        try {
            return YearMonth.of(request.getYear(), request.getMonth());
        } catch (DateTimeException e) {
            throw new IllegalArgumentException("Período inválido: " + request.getYear() + "-" + request.getMonth());
        }
    }
}
