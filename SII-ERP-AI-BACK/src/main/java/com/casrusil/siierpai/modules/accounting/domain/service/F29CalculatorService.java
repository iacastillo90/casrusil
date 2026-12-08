package com.casrusil.siierpai.modules.accounting.domain.service;

import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.model.F29Report;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.fees.domain.model.FeeReceipt;
import com.casrusil.siierpai.modules.fees.domain.port.out.FeeReceiptRepository;
import com.casrusil.siierpai.modules.accounting.domain.model.AnomalyWarning;
import com.casrusil.siierpai.modules.accounting.domain.model.DraftF29;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.modules.annual_close.domain.model.CompanyTaxProfile;
import com.casrusil.siierpai.modules.annual_close.domain.port.CompanyTaxProfileRepositoryPort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import com.casrusil.siierpai.modules.integration_chile_data.domain.model.LegalParameterCode;
import com.casrusil.siierpai.modules.integration_chile_data.domain.port.out.LegalParameterProvider;
import java.math.RoundingMode;


/**
 * Service for calculating Chilean F29 (VAT Declaration).
 * Based on standard Chilean accounting codes and SII regulations.
 */
@Service
public class F29CalculatorService {

    // Chilean Account Codes. Se aceptan ambos planes sembrados: el detallado
    // (ChileanChartOfAccountsSeeder) y el canónico (1.1.01.001, etc.).
    private static final Set<String> IVA_DEBITO_FISCAL_CODES = Set.of("210401", "2.1.04.001");
    private static final Set<String> IVA_CREDITO_FISCAL_CODES = Set.of("110801", "1.1.08.001");
    private static final String VENTAS_EXENTAS = "410102"; // Exempt sales

    private final AccountingEntryRepository accountingEntryRepository;
    private final FeeReceiptRepository feeReceiptRepository;
    private final AnomalyDetectionService anomalyDetectionService;

    private final LegalParameterProvider legalParameters;

    /** Perfil tributario (régimen y tasa PPM). Puede ser null en tests antiguos: entonces no hay PPM. */
    private final CompanyTaxProfileRepositoryPort taxProfiles;

    @Autowired
    public F29CalculatorService(AccountingEntryRepository accountingEntryRepository,
            FeeReceiptRepository feeReceiptRepository,
            AnomalyDetectionService anomalyDetectionService,
            LegalParameterProvider legalParameters,
            CompanyTaxProfileRepositoryPort taxProfiles) {
        this.accountingEntryRepository = accountingEntryRepository;
        this.feeReceiptRepository = feeReceiptRepository;
        this.anomalyDetectionService = anomalyDetectionService;
        this.legalParameters = legalParameters;
        this.taxProfiles = taxProfiles;
    }

    /** Sin perfil tributario (compatibilidad): el F29 sale sin PPM y lo advierte. */
    public F29CalculatorService(AccountingEntryRepository accountingEntryRepository,
            FeeReceiptRepository feeReceiptRepository,
            AnomalyDetectionService anomalyDetectionService,
            LegalParameterProvider legalParameters) {
        this(accountingEntryRepository, feeReceiptRepository, anomalyDetectionService, legalParameters, null);
    }

    /**
     * Calculate F29 VAT declaration for a given period.
     * 
     * @param companyId Company identifier
     * @param period    Year-Month period (e.g., 2025-12)
     * @return F29Report with VAT calculations
     */
    public F29Report calculateF29(CompanyId companyId, YearMonth period) {
        LocalDate start = period.atDay(1);
        LocalDate end = period.atEndOfMonth();

        List<AccountingEntry> entries = accountingEntryRepository
                .findByCompanyIdAndEntryDateBetween(companyId, start, end);

        PeriodVat month = aggregate(entries, start, end);
        List<String> evidenceIds = new ArrayList<>(month.evidence());

        BigDecimal totalSalesTaxable = month.salesTaxable();
        BigDecimal totalSalesExempt = month.salesExempt();
        BigDecimal totalPurchasesTaxable = month.purchasesTaxable();
        BigDecimal totalPurchasesExempt = month.purchasesExempt();
        BigDecimal vatDebit = month.vatDebit();
        BigDecimal vatCredit = month.vatCredit().add(month.vatCreditCommonUse());

        // --- Proporcionalidad (art. 23 N°3 Ley IVA, art. 43 Reglamento) ---
        // Solo el IVA de compras de USO COMÚN (cuenta 110802) se castiga con el
        // factor; el IVA de compras destinadas a operaciones afectas se usa
        // completo. Antes se castigaba todo el crédito apenas hubiera una venta
        // exenta (con el dataset de evals el F29 daba 35.467 en vez de 30.400).
        // ❔ El factor se calcula con las ventas acumuladas desde enero hasta el
        // mes declarado; verificar contra el texto vigente del art. 43 del
        // Reglamento (DS 55) antes de usar en producción.
        BigDecimal usableCommonUse = month.vatCreditCommonUse();
        if (usableCommonUse.signum() > 0) {
            LocalDate yearStart = LocalDate.of(period.getYear(), 1, 1);
            PeriodVat ytd = aggregate(
                    accountingEntryRepository.findByCompanyIdAndEntryDateBetween(companyId, yearStart, end),
                    yearStart, end);
            BigDecimal totalVentas = ytd.salesTaxable().add(ytd.salesExempt());
            BigDecimal factor = totalVentas.signum() > 0
                    ? ytd.salesTaxable().divide(totalVentas, 4, RoundingMode.HALF_UP)
                    : BigDecimal.ONE;
            usableCommonUse = usableCommonUse.multiply(factor).setScale(0, RoundingMode.HALF_UP);
        }
        BigDecimal usableVatCredit = month.vatCredit().add(usableCommonUse);

        // Calculate net VAT payable
        BigDecimal vatPayable = vatDebit.subtract(usableVatCredit);

        // Sum Fee Retentions for the period
        List<FeeReceipt> fees = feeReceiptRepository.findByCompanyIdAndIssueDateBetween(companyId, start, end);
        BigDecimal feeWithholding = fees.stream()
                .map(FeeReceipt::getRetentionAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // La tasa BHE vigente en el período sale de legal_parameters
        // (FEES_RETENTION_RATE); sin tasa cargada, 422. Solo se consulta si hay
        // retenciones que informar.
        BigDecimal bheRate = null;
        if (feeWithholding.compareTo(BigDecimal.ZERO) > 0) {
            bheRate = legalParameters.require(LegalParameterCode.FEES_RETENTION_RATE, start)
                    .movePointRight(2).stripTrailingZeros();
        }

        // --- PPM (art. 84 LIR), código 062 ---
        // Base: ingresos brutos del mes = ventas netas afectas + exentas, leídas de
        // los asientos (las mismas cuentas que el 503). Tasa: la del perfil
        // tributario de la empresa (PUT /annual-close/tax-profile), como fracción.
        // Sin perfil o sin tasa no se inventa una: PPM 0 y una advertencia.
        List<String> warnings = new ArrayList<>();
        BigDecimal ppmRate = null;
        BigDecimal ppmBase = totalSalesTaxable.add(totalSalesExempt);
        BigDecimal ppmAmount = BigDecimal.ZERO;
        CompanyTaxProfile profile = taxProfiles == null ? null
                : taxProfiles.findByCompanyId(companyId.getValue().toString()).orElse(null);
        if (profile == null) {
            warnings.add("La empresa no tiene perfil tributario: el F29 no incluye PPM (código 062). "
                    + "Cárgalo en el perfil tributario (régimen y tasa PPM).");
        } else if (profile.getPpmRate() == null || profile.getPpmRate().signum() <= 0) {
            ppmRate = profile.getPpmRate();
            warnings.add("El perfil tributario no tiene tasa PPM: el F29 no incluye PPM (código 062).");
        } else {
            ppmRate = profile.getPpmRate();
            ppmAmount = ppmBase.multiply(ppmRate).setScale(0, RoundingMode.HALF_UP);
        }

        // Calculate final total to pay
        BigDecimal vatToPay = vatPayable.max(BigDecimal.ZERO);
        BigDecimal recoverable = vatPayable.min(BigDecimal.ZERO).abs();
        // El remanente de IVA no se descuenta del PPM ni de la retención: se arrastra (código 077).
        BigDecimal totalPayable = vatToPay.add(feeWithholding).add(ppmAmount);

        // Generar detalle de líneas SII
        List<F29Report.F29Line> details = new ArrayList<>();

        // Débitos (Ventas)
        if (vatDebit.compareTo(BigDecimal.ZERO) > 0) {
            // Code 538: Débito Fiscal IVA
            details.add(new F29Report.F29Line("538", "Débito Fiscal IVA", vatDebit));
        }
        if (totalSalesTaxable.compareTo(BigDecimal.ZERO) > 0) {
            // Code 503: Ventas Netas
            details.add(new F29Report.F29Line("503", "Ventas Netas", totalSalesTaxable));
        }
        if (totalSalesExempt.compareTo(BigDecimal.ZERO) > 0) {
            // ❔ Código del F29 para ventas exentas no verificado en el formulario
            // vigente: se informa sin código SII.
            details.add(new F29Report.F29Line("—", "Ventas exentas o no gravadas (neto)", totalSalesExempt));
        }

        // Créditos (Compras)
        if (vatCredit.compareTo(BigDecimal.ZERO) > 0) {
            // Code 520: Crédito Fiscal IVA
            details.add(new F29Report.F29Line("520", "Crédito Fiscal IVA", usableVatCredit));
        }

        if (vatToPay.compareTo(BigDecimal.ZERO) > 0) {
            details.add(new F29Report.F29Line("089", "Impuesto Determinado", vatToPay));
        } else {
            // Code 077: Remanente Crédito Fiscal
            details.add(new F29Report.F29Line("077", "Remanente Crédito Fiscal", recoverable));
        }

        if (feeWithholding.compareTo(BigDecimal.ZERO) > 0) {
            details.add(new F29Report.F29Line("151", String.format("Retención Honorarios (%s%%)", bheRate.toPlainString()), feeWithholding));
        }

        if (ppmAmount.signum() > 0) {
            details.add(new F29Report.F29Line("563", "Base imponible PPM (ingresos brutos del mes)", ppmBase));
            details.add(new F29Report.F29Line("062", String.format("PPM neto determinado (%s%%)",
                    ppmRate.movePointRight(2).stripTrailingZeros().toPlainString()), ppmAmount));
        }

        return new F29Report(
                period,
                totalSalesTaxable,
                totalSalesExempt,
                totalPurchasesTaxable,
                totalPurchasesExempt,
                vatDebit,
                vatCredit,
                vatToPay,
                recoverable,
                feeWithholding,
                totalPayable,
                details,
                evidenceIds,
                ppmAmount,
                ppmRate,
                warnings);
    }

    /** Totales de IVA de un rango, leídos de los asientos (excluye asientos de cierre). */
    private record PeriodVat(BigDecimal salesTaxable, BigDecimal salesExempt, BigDecimal purchasesTaxable,
            BigDecimal purchasesExempt, BigDecimal vatDebit, BigDecimal vatCredit, BigDecimal vatCreditCommonUse,
            List<String> evidence) {
    }

    private static final Set<String> IVA_CREDITO_USO_COMUN_CODES = Set.of("110802");
    private static final Set<String> VENTAS_AFECTAS_CODES = Set.of("410101", "4.1.01.001");
    private static final Set<String> VENTAS_EXENTAS_CODES = Set.of(VENTAS_EXENTAS);
    private static final Set<String> PROVEEDORES_CODES = Set.of("210101", "2.1.01.001", "210105", "2.1.01.005");

    private PeriodVat aggregate(List<AccountingEntry> entries, LocalDate start, LocalDate end) {
        BigDecimal salesTaxable = BigDecimal.ZERO;
        BigDecimal salesExempt = BigDecimal.ZERO;
        BigDecimal purchasesTaxable = BigDecimal.ZERO;
        BigDecimal purchasesExempt = BigDecimal.ZERO;
        BigDecimal vatDebit = BigDecimal.ZERO;
        BigDecimal vatCredit = BigDecimal.ZERO;
        BigDecimal vatCreditCommonUse = BigDecimal.ZERO;
        List<String> evidence = new ArrayList<>();

        for (AccountingEntry entry : entries) {
            LocalDate entryDate = entry.getEntryDate();
            if (entryDate.isBefore(start) || entryDate.isAfter(end)) {
                continue;
            }
            // El asiento de cierre salda las cuentas de resultado: no es una venta
            // ni una compra y anularía la base imponible del mes.
            if (entry.getType() == com.casrusil.siierpai.modules.accounting.domain.model.EntryType.CLOSING) {
                continue;
            }
            evidence.add(String.format("Date: %s | Desc: %s | Ref: %s %s | ID: %s",
                    entryDate,
                    entry.getDescription(),
                    entry.getReferenceType() != null ? entry.getReferenceType() : "N/A",
                    entry.getReferenceId() != null ? entry.getReferenceId() : "N/A",
                    entry.getId()));

            boolean hasVatCredit = false;
            BigDecimal purchaseNet = BigDecimal.ZERO;
            for (AccountingEntryLine line : entry.getLines()) {
                String code = line.accountCode();
                BigDecimal debit = line.debit() != null ? line.debit() : BigDecimal.ZERO;
                BigDecimal credit = line.credit() != null ? line.credit() : BigDecimal.ZERO;
                if (IVA_DEBITO_FISCAL_CODES.contains(code)) {
                    vatDebit = vatDebit.add(credit).subtract(debit);
                } else if (IVA_CREDITO_FISCAL_CODES.contains(code)) {
                    vatCredit = vatCredit.add(debit).subtract(credit);
                    hasVatCredit = true;
                } else if (IVA_CREDITO_USO_COMUN_CODES.contains(code)) {
                    vatCreditCommonUse = vatCreditCommonUse.add(debit).subtract(credit);
                    hasVatCredit = true;
                } else if (VENTAS_AFECTAS_CODES.contains(code)) {
                    salesTaxable = salesTaxable.add(credit).subtract(debit);
                } else if (VENTAS_EXENTAS_CODES.contains(code)) {
                    salesExempt = salesExempt.add(credit).subtract(debit);
                } else if (!PROVEEDORES_CODES.contains(code)) {
                    purchaseNet = purchaseNet.add(debit).subtract(credit);
                }
                // "Otros ingresos" (4201, p. ej. un aporte de caja) ya no cuenta como
                // venta neta: el F29 solo considera las cuentas de ventas.
            }
            if (entry.getType() == com.casrusil.siierpai.modules.accounting.domain.model.EntryType.PURCHASE) {
                if (hasVatCredit) {
                    purchasesTaxable = purchasesTaxable.add(purchaseNet);
                } else {
                    purchasesExempt = purchasesExempt.add(purchaseNet);
                }
            }
        }
        return new PeriodVat(salesTaxable, salesExempt, purchasesTaxable, purchasesExempt, vatDebit, vatCredit,
                vatCreditCommonUse, evidence);
    }

    /**
     * Calculate F29 Draft with Anomaly Detection (The Safety Net).
     */
    public DraftF29 calculateDraftF29(CompanyId companyId, YearMonth period) {
        F29Report report = calculateF29(companyId, period);
        List<AnomalyWarning> warnings = anomalyDetectionService.detectAnomalies(report);

        boolean isSafe = warnings.stream().noneMatch(w -> w.severity() == AnomalyWarning.Severity.CRITICAL);

        return new DraftF29(report, warnings, isSafe);
    }

    /**
     * Legacy method for backward compatibility.
     * 
     * @deprecated Use calculateF29() which returns F29Report instead.
     */
    @Deprecated
    public F29Summary calculateF29Legacy(CompanyId companyId, YearMonth period) {
        F29Report report = calculateF29(companyId, period);
        return new F29Summary(
                report.period(),
                report.vatDebit(),
                report.vatCredit(),
                report.vatPayable());
    }

    /**
     * @deprecated Use F29Report instead
     */
    @Deprecated
    public record F29Summary(YearMonth period, BigDecimal vatDebit, BigDecimal vatCredit, BigDecimal vatPayable) {
    }
}
