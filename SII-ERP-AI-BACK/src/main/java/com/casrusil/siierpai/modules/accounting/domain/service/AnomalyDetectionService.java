package com.casrusil.siierpai.modules.accounting.domain.service;

import com.casrusil.siierpai.modules.accounting.domain.model.AnomalyWarning;
import com.casrusil.siierpai.modules.accounting.domain.model.F29Report;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.springframework.stereotype.Service;

import com.casrusil.siierpai.modules.accounting.domain.model.EntryType;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
import com.casrusil.siierpai.shared.util.ClpFormat;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 🧠 FERRARI ENGINE PHASE 4: Servicio de detección de anomalías mejorado.
 * 
 * <p>
 * Analiza reportes financieros y facturas para identificar situaciones
 * inusuales o potencialmente erróneas antes de la declaración.
 * 
 * <h2>Reglas Aplicadas:</h2>
 * <ul>
 * <li><strong>Margen Negativo:</strong> IVA Crédito > Débito</li>
 * <li><strong>Volumen de Compras:</strong> Compras > $10M</li>
 * <li><strong>Pico de IVA:</strong> Débito > 150% del promedio</li>
 * <li><strong>Facturas Duplicadas:</strong> Mismo RUT + Folio + Monto</li>
 * <li><strong>Gastos Inusuales:</strong> Gastos > 200% del promedio</li>
 * </ul>
 * 
 * @see AnomalyWarning
 * @see F29Report
 * @since 2.0 - Ferrari Engine Phase 4
 */
@Service
public class AnomalyDetectionService {

    private static final BigDecimal HIGH_PURCHASE_THRESHOLD = new BigDecimal("10000000"); // 10 Million
    private static final BigDecimal VAT_SPIKE_THRESHOLD_PERCENT = new BigDecimal("1.50"); // 50% increase
    private static final BigDecimal EXPENSE_SPIKE_THRESHOLD = new BigDecimal("2.0"); // 200% of average
    private static final Set<String> VAT_DEBIT_ACCOUNT_CODES = Set.of("210401", "2.1.04.001");
    /** Meses anteriores que se promedian. */
    static final int HISTORY_MONTHS = 3;
    /** Sin historia de IVA débito para comparar: "sin datos suficientes". */
    public static final String VAT_SPIKE_NO_DATA = "VAT_SPIKE_NO_DATA";
    /** Sin historia de compras para comparar: "sin datos suficientes". */
    public static final String EXPENSE_SPIKE_NO_DATA = "EXPENSE_SPIKE_NO_DATA";

    private final InvoiceRepository invoiceRepository;
    private final AccountingEntryRepository accountingEntryRepository;

    public AnomalyDetectionService(InvoiceRepository invoiceRepository, AccountingEntryRepository accountingEntryRepository) {
        this.invoiceRepository = invoiceRepository;
        this.accountingEntryRepository = accountingEntryRepository;
    }

    /**
     * Promedio de IVA débito de los meses anteriores que tienen asientos.
     *
     * <p>B03/F06: antes un error del repositorio se ignoraba y, sin historia, se comparaba
     * contra un promedio fijo de $500.000. Ahora el error se propaga (lo informa quien
     * llama) y, si ningún mes anterior tiene asientos, no hay promedio
     * ({@link Optional#empty()}): la regla avisa "sin datos suficientes".</p>
     */
    Optional<BigDecimal> averageVatDebit(CompanyId companyId, YearMonth currentPeriod) {
        BigDecimal total = BigDecimal.ZERO;
        int months = 0;
        for (int i = 1; i <= HISTORY_MONTHS; i++) {
            YearMonth past = currentPeriod.minusMonths(i);
            List<AccountingEntry> entries = accountingEntryRepository
                    .findByCompanyIdAndEntryDateBetween(companyId, past.atDay(1), past.atEndOfMonth())
                    .stream()
                    .filter(e -> e.getType() != EntryType.CLOSING)
                    .toList();
            if (entries.isEmpty()) {
                continue;
            }
            BigDecimal monthVat = entries.stream()
                    .flatMap(e -> e.getLines().stream())
                    .filter(l -> VAT_DEBIT_ACCOUNT_CODES.contains(l.accountCode()))
                    .map(l -> nz(l.credit()).subtract(nz(l.debit())))
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            total = total.add(monthVat);
            months++;
        }
        return months > 0
                ? Optional.of(total.divide(BigDecimal.valueOf(months), 2, RoundingMode.HALF_UP))
                : Optional.empty();
    }

    /**
     * Detecta anomalías en el reporte F29 de la empresa.
     *
     * <p>El pico de IVA se compara con el promedio real de los meses anteriores de esa
     * empresa. Sin historia, se devuelve una advertencia INFO {@value #VAT_SPIKE_NO_DATA}
     * ("sin datos suficientes") en vez de inventar un promedio.</p>
     */
    public List<AnomalyWarning> detectAnomalies(CompanyId companyId, F29Report currentReport) {
        List<AnomalyWarning> warnings = new ArrayList<>();

        // Rule 1: Negative Margin (VAT Credit > VAT Debit)
        if (currentReport.vatCredit().compareTo(currentReport.vatDebit()) > 0) {
            warnings.add(new AnomalyWarning(
                    "NEG_MARGIN",
                    "El IVA Crédito supera al IVA Débito. ¿Tuviste más compras que ventas este mes?",
                    AnomalyWarning.Severity.WARNING));
        }

        // Rule 2: High Purchase Volume
        if (currentReport.totalPurchasesTaxable().compareTo(HIGH_PURCHASE_THRESHOLD) > 0) {
            warnings.add(new AnomalyWarning(
                    "HIGH_PURCHASE",
                    "El monto de compras netas supera los $10.000.000. Verifica que todas las facturas sean del giro.",
                    AnomalyWarning.Severity.INFO));
        }

        // Rule 3: VAT Debit Spike contra la historia real de la empresa.
        Optional<BigDecimal> average = averageVatDebit(companyId, currentReport.period());
        if (average.isEmpty()) {
            warnings.add(new AnomalyWarning(
                    VAT_SPIKE_NO_DATA,
                    "Sin datos suficientes para comparar el IVA Débito: no hay asientos en los "
                            + HISTORY_MONTHS + " meses anteriores a " + currentReport.period() + ".",
                    AnomalyWarning.Severity.INFO));
        } else if (average.get().signum() > 0
                && currentReport.vatDebit().compareTo(average.get().multiply(VAT_SPIKE_THRESHOLD_PERCENT)) > 0) {
            warnings.add(new AnomalyWarning(
                    "VAT_SPIKE",
                    String.format("El IVA Débito (%s) supera en más de un 50%% al promedio de los meses anteriores (%s).",
                            ClpFormat.format(currentReport.vatDebit()), ClpFormat.format(average.get())),
                    AnomalyWarning.Severity.WARNING));
        }

        return warnings;
    }

    /**
     * 🆕 FERRARI ENGINE: Detecta facturas duplicadas en un período.
     * 
     * <p>
     * Criterio de duplicado: Mismo RUT emisor + Folio + Monto total
     * 
     * @param companyId ID de la empresa
     * @param period    Período a analizar
     * @return Lista de facturas duplicadas
     */
    public List<Invoice> detectDuplicateInvoices(CompanyId companyId, YearMonth period) {
        List<Invoice> allInvoices = invoiceRepository.findByCompanyId(companyId);

        // Filtrar por período
        List<Invoice> periodInvoices = allInvoices.stream()
                .filter(inv -> YearMonth.from(inv.getDate()).equals(period))
                .toList();

        // Agrupar por clave única: RUT + Folio + Monto
        Map<String, List<Invoice>> grouped = periodInvoices.stream()
                .collect(Collectors
                        .groupingBy(inv -> inv.getIssuerRut() + "|" + inv.getFolio() + "|" + inv.getTotalAmount()));

        // Retornar solo los grupos con más de 1 factura
        return grouped.values().stream()
                .filter(list -> list.size() > 1)
                .flatMap(List::stream)
                .toList();
    }

    /**
     * 🆕 FERRARI ENGINE: Detecta gastos inusuales comparados con el promedio.
     * 
     * @param companyId     ID de la empresa
     * @param currentPeriod Período actual
     * @return Lista de advertencias de gastos inusuales
     */
    public List<AnomalyWarning> detectUnusualExpenses(CompanyId companyId, YearMonth currentPeriod) {
        List<AnomalyWarning> warnings = new ArrayList<>();
        List<Invoice> purchases = invoiceRepository.findByCompanyId(companyId).stream()
                .filter(inv -> inv.getDate() != null && inv.getTransactionType() == TransactionType.PURCHASE)
                .toList();

        Optional<BigDecimal> averageExpenses = averageExpenses(purchases, currentPeriod);
        if (averageExpenses.isEmpty()) {
            warnings.add(new AnomalyWarning(
                    EXPENSE_SPIKE_NO_DATA,
                    "Sin datos suficientes para comparar los gastos: no hay compras en los "
                            + HISTORY_MONTHS + " meses anteriores a " + currentPeriod + ".",
                    AnomalyWarning.Severity.INFO));
            return warnings;
        }

        BigDecimal currentExpenses = purchases.stream()
                .filter(inv -> YearMonth.from(inv.getDate()).equals(currentPeriod))
                .map(inv -> nz(inv.getNetAmount()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        if (averageExpenses.get().signum() > 0
                && currentExpenses.compareTo(averageExpenses.get().multiply(EXPENSE_SPIKE_THRESHOLD)) > 0) {
            warnings.add(new AnomalyWarning(
                    "EXPENSE_SPIKE",
                    String.format("Los gastos del mes (%s) superan el doble del promedio de los meses anteriores (%s). Revisa las compras.",
                            ClpFormat.format(currentExpenses), ClpFormat.format(averageExpenses.get())),
                    AnomalyWarning.Severity.WARNING));
        }

        return warnings;
    }

    /**
     * 🆕 FERRARI ENGINE: Análisis completo de anomalías para el dashboard.
     * 
     * @param companyId ID de la empresa
     * @param period    Período a analizar
     * @param f29Report Reporte F29 del período
     * @return Lista consolidada de todas las anomalías detectadas
     */
    public List<AnomalyWarning> detectAllAnomalies(CompanyId companyId, YearMonth period, F29Report f29Report) {
        List<AnomalyWarning> allWarnings = new ArrayList<>();

        // 1. Anomalías del F29
        allWarnings.addAll(detectAnomalies(companyId, f29Report));

        // 2. Facturas duplicadas
        List<Invoice> duplicates = detectDuplicateInvoices(companyId, period);
        if (!duplicates.isEmpty()) {
            allWarnings.add(new AnomalyWarning(
                    "DUPLICATE_INVOICES",
                    String.format("Se detectaron %d facturas duplicadas. Revisar importaciones.", duplicates.size()),
                    AnomalyWarning.Severity.CRITICAL));
        }

        // 3. Gastos inusuales
        allWarnings.addAll(detectUnusualExpenses(companyId, period));

        return allWarnings;
    }

    /**
     * Promedio de compras netas de los meses anteriores que tienen compras. Vacío si
     * ninguno tiene (antes el promedio quedaba en $0 y cualquier compra era un "pico").
     */
    private Optional<BigDecimal> averageExpenses(List<Invoice> purchases, YearMonth current) {
        BigDecimal total = BigDecimal.ZERO;
        int months = 0;
        for (int i = 1; i <= HISTORY_MONTHS; i++) {
            YearMonth past = current.minusMonths(i);
            List<Invoice> monthPurchases = purchases.stream()
                    .filter(inv -> YearMonth.from(inv.getDate()).equals(past))
                    .toList();
            if (monthPurchases.isEmpty()) {
                continue;
            }
            total = total.add(monthPurchases.stream().map(inv -> nz(inv.getNetAmount()))
                    .reduce(BigDecimal.ZERO, BigDecimal::add));
            months++;
        }
        return months > 0
                ? Optional.of(total.divide(BigDecimal.valueOf(months), 2, RoundingMode.HALF_UP))
                : Optional.empty();
    }

    private static BigDecimal nz(BigDecimal value) {
        return value != null ? value : BigDecimal.ZERO;
    }
}
