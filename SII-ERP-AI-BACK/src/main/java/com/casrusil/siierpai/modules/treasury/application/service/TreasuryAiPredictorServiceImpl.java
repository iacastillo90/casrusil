package com.casrusil.siierpai.modules.treasury.application.service;

import com.casrusil.siierpai.modules.accounting.application.service.DefaultAccountResolver;
import com.casrusil.siierpai.modules.accounting.application.service.DefaultAccountRole;
import com.casrusil.siierpai.modules.accounting.application.service.InvoiceDueDatePolicy;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountConstants;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountMovement;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountRepository;
import com.casrusil.siierpai.modules.accounting.domain.service.AccountingEntryService;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.model.PaymentStatus;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository;
import com.casrusil.siierpai.modules.treasury.domain.port.in.TreasuryAiPredictorUseCase;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Proyección de tesorería con datos reales (ronda P4, B17).
 *
 * <ul>
 * <li><b>Saldo inicial</b>: saldo de Caja y Banco en el libro mayor a hoy.</li>
 * <li><b>Cobros</b>: documentos de venta abiertos (pendientes o vencidos), por su
 * saldo pendiente, en su fecha de vencimiento. Las notas de crédito restan.</li>
 * <li><b>Pagos</b>: documentos de compra abiertos, por su saldo, en su vencimiento.</li>
 * <li><b>Vencimiento</b> (B28): el del documento si es posterior a la emisión; si no,
 * la emisión más el plazo de pago configurado ({@link InvoiceDueDatePolicy}, 30 días
 * por omisión). Antes se tomaba la emisión y todo el mes quedaba "vencido".</li>
 * <li><b>Saldo pendiente</b>: total del documento menos los pagos registrados con
 * {@code POST /accounting/ledger/partners/payments} (asientos {@code PAYMENT} cuya
 * referencia es el id de la factura). Una factura pagada del todo queda fuera.</li>
 * <li>Lo ya vencido se proyecta en el primer día y se advierte.</li>
 * <li><b>Solo documentos contabilizados</b> (B34): un documento sin asiento (p. ej. una
 * factura emitida que el SII aún no acepta) no se suma a cobros ni pagos; se informa
 * aparte como "sin contabilizar" ({@code unpostedReceivables}, {@code unpostedPayables}).
 * Es la misma regla de cuentas corrientes y del cierre, que se arman desde el libro
 * mayor, y la del registro de pagos, que rechaza una factura sin asiento.</li>
 * </ul>
 *
 * <p>No hay supuestos fijos (ni saldo base, ni fluctuación diaria, ni pagos de
 * IVA o sueldos inventados): si no hay movimientos de caja o banco ni documentos
 * abiertos, la respuesta lo dice y no trae proyección.</p>
 */
@Service
public class TreasuryAiPredictorServiceImpl implements TreasuryAiPredictorUseCase {

    static final String SOURCE = "Libro mayor (Caja y Banco) y documentos abiertos con su vencimiento";
    /** Tipo de referencia de los asientos de pago de una factura (registro de pagos, B2). */
    static final String PAYMENT_REFERENCE_TYPE =
            com.casrusil.siierpai.modules.accounting.application.service.PartnerPaymentService.REFERENCE_TYPE;
    private static final LocalDate LEDGER_START = LocalDate.of(1900, 1, 1);
    private static final int MAX_DAYS = 365;

    private final InvoiceRepository invoiceRepository;
    private final AccountingEntryService accountingEntryService;
    private final AccountRepository accountRepository;
    private final DefaultAccountResolver accountResolver;
    private final AccountingEntryRepository entryRepository;
    private final InvoiceDueDatePolicy dueDatePolicy;
    private final Clock clock;

    @org.springframework.beans.factory.annotation.Autowired
    public TreasuryAiPredictorServiceImpl(InvoiceRepository invoiceRepository,
            AccountingEntryService accountingEntryService,
            AccountRepository accountRepository,
            DefaultAccountResolver accountResolver,
            AccountingEntryRepository entryRepository,
            InvoiceDueDatePolicy dueDatePolicy) {
        this(invoiceRepository, accountingEntryService, accountRepository, accountResolver, entryRepository,
                dueDatePolicy, Clock.systemDefaultZone());
    }

    TreasuryAiPredictorServiceImpl(InvoiceRepository invoiceRepository,
            AccountingEntryService accountingEntryService,
            AccountRepository accountRepository,
            DefaultAccountResolver accountResolver,
            AccountingEntryRepository entryRepository,
            InvoiceDueDatePolicy dueDatePolicy,
            Clock clock) {
        this.invoiceRepository = invoiceRepository;
        this.accountingEntryService = accountingEntryService;
        this.accountRepository = accountRepository;
        this.accountResolver = accountResolver;
        this.entryRepository = entryRepository;
        this.dueDatePolicy = dueDatePolicy;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public AiForecastReport predictCashFlow(CompanyId companyId, int daysToPredict) {
        int days = Math.max(1, Math.min(daysToPredict, MAX_DAYS));
        LocalDate today = LocalDate.now(clock);
        LocalDate horizon = today.plusDays(days);

        // 1. Saldo real de Caja + Banco.
        BigDecimal liquidity = BigDecimal.ZERO;
        boolean hasCashMovements = false;
        for (String account : cashAccounts(companyId)) {
            List<AccountMovement> ledger = accountingEntryService.getLedger(companyId, account, LEDGER_START, today);
            if (!ledger.isEmpty()) {
                hasCashMovements = true;
                liquidity = liquidity.add(ledger.get(ledger.size() - 1).balance());
            }
        }

        // 2. Documentos abiertos por fecha de vencimiento.
        TreeMap<LocalDate, BigDecimal> inflowsByDay = new TreeMap<>();
        TreeMap<LocalDate, BigDecimal> outflowsByDay = new TreeMap<>();
        BigDecimal overdueReceivables = BigDecimal.ZERO;
        BigDecimal overduePayables = BigDecimal.ZERO;
        int overdueReceivableDocs = 0;
        int overduePayableDocs = 0;
        int beyondHorizon = 0;
        int openDocs = 0;
        LocalDate firstDay = today.plusDays(1);
        List<AccountingEntry> entries = entryRepository.findByCompanyId(companyId);
        Map<String, BigDecimal> paidByInvoice = paymentsByInvoice(entries);
        Set<UUID> postedInvoices = postedInvoiceIds(entries);
        BigDecimal unpostedReceivables = BigDecimal.ZERO;
        BigDecimal unpostedPayables = BigDecimal.ZERO;
        int unpostedDocs = 0;
        for (Invoice invoice : invoiceRepository.findByCompanyId(companyId)) {
            if (!isOpen(invoice)) {
                continue;
            }
            BigDecimal amount = pendingAmount(invoice, paidByInvoice);
            if (amount.signum() == 0) {
                continue;
            }
            boolean sale = invoice.getTransactionType() == TransactionType.SALE;
            if (invoice.getId() == null || !postedInvoices.contains(invoice.getId())) {
                // B34: sin asiento no es cuenta por cobrar ni por pagar todavía.
                unpostedDocs++;
                if (sale) {
                    unpostedReceivables = unpostedReceivables.add(amount);
                } else {
                    unpostedPayables = unpostedPayables.add(amount);
                }
                continue;
            }
            openDocs++;
            LocalDate due = dueDatePolicy.dueDate(invoice);
            if (due == null || due.isAfter(horizon)) {
                beyondHorizon++;
                continue;
            }
            if (!due.isAfter(today)) {
                // Lo que vence hoy se proyecta mañana, pero vencido es solo lo anterior a hoy
                // (mismo criterio que cuentas corrientes).
                if (due.isBefore(today)) {
                    if (sale) {
                        overdueReceivables = overdueReceivables.add(amount);
                        overdueReceivableDocs++;
                    } else {
                        overduePayables = overduePayables.add(amount);
                        overduePayableDocs++;
                    }
                }
                due = firstDay;
            }
            (sale ? inflowsByDay : outflowsByDay).merge(due, amount, BigDecimal::add);
        }

        String unpostedAlert = unpostedDocs == 0 ? null
                : unpostedDocs + (unpostedDocs == 1 ? " documento" : " documentos") + " sin contabilizar ("
                        + (unpostedReceivables.signum() != 0 ? "por cobrar " + clp(unpostedReceivables) : "")
                        + (unpostedReceivables.signum() != 0 && unpostedPayables.signum() != 0 ? ", " : "")
                        + (unpostedPayables.signum() != 0 ? "por pagar " + clp(unpostedPayables) : "")
                        + "), por ejemplo facturas emitidas que el SII aún no acepta: no se suman a la proyección "
                        + "hasta que tengan su asiento.";

        if (!hasCashMovements && openDocs == 0) {
            return new AiForecastReport(BigDecimal.ZERO, BigDecimal.ZERO, "POSITIVE",
                    unpostedAlert == null ? List.of() : List.of(unpostedAlert), List.of(), false,
                    false, "No hay datos para proyectar: todavía no hay movimientos de caja o banco ni facturas "
                            + "abiertas contabilizadas con vencimiento. Registra movimientos o sincroniza el SII.",
                    SOURCE, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, 0,
                    unpostedReceivables, unpostedPayables, unpostedDocs);
        }

        // 3. Saldo día a día.
        List<ForecastPoint> points = new ArrayList<>();
        List<String> alerts = new ArrayList<>();
        BigDecimal balance = liquidity;
        BigDecimal totalIn = BigDecimal.ZERO;
        BigDecimal totalOut = BigDecimal.ZERO;
        LocalDate firstNegative = null;
        for (int i = 1; i <= days; i++) {
            LocalDate day = today.plusDays(i);
            BigDecimal in = inflowsByDay.getOrDefault(day, BigDecimal.ZERO);
            BigDecimal out = outflowsByDay.getOrDefault(day, BigDecimal.ZERO);
            totalIn = totalIn.add(in);
            totalOut = totalOut.add(out);
            balance = balance.add(in).subtract(out);
            points.add(new ForecastPoint(day.toString(), balance, in, out));
            if (firstNegative == null && balance.signum() < 0) {
                firstNegative = day;
            }
        }

        if (firstNegative != null) {
            alerts.add("El saldo proyectado queda negativo el " + firstNegative
                    + " si los cobros y pagos ocurren en su vencimiento.");
        }
        if (overdueReceivableDocs > 0) {
            alerts.add(overdueReceivableDocs + " documentos por cobrar vencidos por " + clp(overdueReceivables)
                    + ": se proyectan como cobrados mañana; confirma con el cliente.");
        }
        if (overduePayableDocs > 0) {
            alerts.add(overduePayableDocs + " documentos por pagar vencidos por " + clp(overduePayables)
                    + ": se proyectan como pagados mañana.");
        }
        if (!hasCashMovements) {
            alerts.add("No hay movimientos en Caja ni en Banco: el saldo inicial se toma como $0.");
        }
        if (unpostedAlert != null) {
            alerts.add(unpostedAlert);
        }

        String message = "Proyección a " + days + " días con el saldo de Caja y Banco y " + openDocs
                + " documentos abiertos. Los cobros y pagos se ubican en su fecha de vencimiento"
                + (beyondHorizon > 0 ? "; " + beyondHorizon + " vencen después del horizonte" : "") + ".";
        String trend = balance.compareTo(liquidity) >= 0 ? "POSITIVE" : "NEGATIVE";
        return new AiForecastReport(liquidity, balance, trend, alerts, points, true, false, message, SOURCE,
                totalIn, totalOut, overdueReceivables, overduePayables, beyondHorizon,
                unpostedReceivables, unpostedPayables, unpostedDocs);
    }

    /** Facturas con asiento propio (el asiento de la factura lleva su id como documento origen). */
    private static Set<UUID> postedInvoiceIds(List<AccountingEntry> entries) {
        Set<UUID> posted = new java.util.HashSet<>();
        for (AccountingEntry entry : entries) {
            if (entry.getSourceDocumentId() != null) {
                posted.add(entry.getSourceDocumentId());
            }
        }
        return posted;
    }

    /**
     * Pagos registrados por factura: suma de los asientos PAYMENT, por id de la factura.
     * Recorre todos los asientos de la empresa; si el volumen crece, cambiar por una
     * consulta filtrada por tipo de referencia (coordinacion/DEUDA-TECNICA.md, V5-01).
     */
    private static Map<String, BigDecimal> paymentsByInvoice(List<AccountingEntry> entries) {
        Map<String, BigDecimal> paid = new HashMap<>();
        for (AccountingEntry entry : entries) {
            if (PAYMENT_REFERENCE_TYPE.equals(entry.getReferenceType()) && entry.getReferenceId() != null) {
                paid.merge(entry.getReferenceId(), entry.getTotalDebit(), BigDecimal::add);
            }
        }
        return paid;
    }

    /**
     * Saldo por cobrar o pagar del documento: total menos pagos registrados (nunca
     * negativo). Las notas de crédito restan con su total.
     */
    static BigDecimal pendingAmount(Invoice invoice, Map<String, BigDecimal> paidByInvoice) {
        BigDecimal signed = signedAmount(invoice);
        if (signed.signum() <= 0 || invoice.getId() == null) {
            return signed;
        }
        BigDecimal paid = paidByInvoice.getOrDefault(invoice.getId().toString(), BigDecimal.ZERO);
        BigDecimal pending = signed.subtract(paid);
        return pending.signum() > 0 ? pending : BigDecimal.ZERO;
    }

    /** Cuentas de efectivo: Caja, Banco y la cuenta CASH configurada si es otra. */
    private Set<String> cashAccounts(CompanyId companyId) {
        Set<String> accounts = new LinkedHashSet<>();
        for (String code : List.of(AccountConstants.CAJA, AccountConstants.BANCO)) {
            if (accountRepository.findByCode(companyId, code).isPresent()) {
                accounts.add(code);
            }
        }
        try {
            accounts.add(accountResolver.resolve(companyId, DefaultAccountRole.CASH));
        } catch (RuntimeException e) {
            // Sin cuenta de caja configurada: se usan Caja y Banco del plan estándar.
        }
        return accounts;
    }

    /** Abierto: pendiente o vencido, no anulado, no guía de despacho ni boleta pagada. */
    static boolean isOpen(Invoice invoice) {
        if (invoice.getTransactionType() != TransactionType.SALE
                && invoice.getTransactionType() != TransactionType.PURCHASE) {
            return false;
        }
        PaymentStatus status = invoice.getStatus();
        if (status != PaymentStatus.PENDING && status != PaymentStatus.OVERDUE) {
            return false;
        }
        if (invoice.getType() == InvoiceType.GUIA_DESPACHO_ELECTRONICA) {
            return false;
        }
        String dteStatus = invoice.getDteStatus();
        return dteStatus == null || !dteStatus.toUpperCase(Locale.ROOT).startsWith("RECHAZ");
    }

    /** Las notas de crédito restan del cobro o pago del documento que corrigen. */
    static BigDecimal signedAmount(Invoice invoice) {
        BigDecimal total = invoice.getTotalAmount() != null ? invoice.getTotalAmount() : BigDecimal.ZERO;
        InvoiceType type = invoice.getType();
        boolean creditNote = type == InvoiceType.NOTA_CREDITO_ELECTRONICA
                || type == InvoiceType.NOTA_CREDITO_EXPORTACION_ELECTRONICA;
        return creditNote ? total.negate() : total;
    }

    private static String clp(BigDecimal amount) {
        NumberFormat format = NumberFormat.getIntegerInstance(Locale.forLanguageTag("es-CL"));
        return "$" + format.format(amount);
    }
}
