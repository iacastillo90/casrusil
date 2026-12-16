package com.casrusil.siierpai.modules.accounting.domain.service;

import com.casrusil.siierpai.modules.accounting.domain.model.AccountConstants;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.model.F29Report;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.fees.domain.model.FeeReceipt;
import com.casrusil.siierpai.modules.fees.domain.port.out.FeeReceiptRepository;
import com.casrusil.siierpai.modules.accounting.domain.model.AnomalyWarning;
import com.casrusil.siierpai.modules.accounting.domain.model.DraftF29;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

import com.casrusil.siierpai.modules.compliance.infrastructure.persistence.entity.TaxParameterEntity;
import com.casrusil.siierpai.modules.compliance.infrastructure.persistence.repository.TaxParameterJpaRepository;
import java.math.RoundingMode;


/**
 * Service for calculating Chilean F29 (VAT Declaration).
 * Based on standard Chilean accounting codes and SII regulations.
 */
@Service
public class F29CalculatorService {

    // Chilean Account Codes (from ChileanChartOfAccountsSeeder)
    private static final String IVA_DEBITO_FISCAL = AccountConstants.IVA_DEBITO; // VAT collected on sales
    private static final String IVA_CREDITO_FISCAL = AccountConstants.IVA_CREDITO; // VAT paid on purchases
    private static final String VENTAS_NACIONALES = AccountConstants.VENTAS_NACIONALES; // Taxable sales
    private static final String VENTAS_EXENTAS = AccountConstants.VENTAS_EXENTAS; // Exempt sales
    private static final String COSTO_VENTAS = AccountConstants.COSTO_VENTAS; // Cost of sales (matches Listener)
    private static final String RETENCION_IMPUESTO_UNICO = AccountConstants.RETENCIONES_SEGUNDA_CATEGORIA;
    /** Tipo de referencia de la centralización de remuneraciones (PayrollAccountingListener). */
    private static final String PAYROLL_REFERENCE = "PAYROLL";
    private static final String COST_OF_SALES_REFERENCE = "INVENTORY_COGS";

    private final AccountingEntryRepository accountingEntryRepository;
    private final FeeReceiptRepository feeReceiptRepository;
    private final AnomalyDetectionService anomalyDetectionService;

    private final TaxParameterJpaRepository taxParameterRepository;
    private final com.casrusil.siierpai.modules.compliance.application.service.CompanyTaxSettingsService taxSettingsService;

    public F29CalculatorService(AccountingEntryRepository accountingEntryRepository,
            FeeReceiptRepository feeReceiptRepository,
            AnomalyDetectionService anomalyDetectionService,
            TaxParameterJpaRepository taxParameterRepository,
            com.casrusil.siierpai.modules.compliance.application.service.CompanyTaxSettingsService taxSettingsService) {
        this.accountingEntryRepository = accountingEntryRepository;
        this.feeReceiptRepository = feeReceiptRepository;
        this.anomalyDetectionService = anomalyDetectionService;
        this.taxParameterRepository = taxParameterRepository;
        this.taxSettingsService = taxSettingsService;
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

        // 🚀 FERRARI ENGINE OPTIMIZATION: Query solo el período solicitado
        // ANTES: Escaneaba TODAS las facturas desde el inicio de los tiempos
        // AHORA: Solo las del mes específico (100x más rápido)
        List<AccountingEntry> entries = accountingEntryRepository
                .findByCompanyIdAndEntryDateBetween(companyId, start, end);

        BigDecimal totalSalesTaxable = BigDecimal.ZERO;
        BigDecimal totalSalesExempt = BigDecimal.ZERO;
        BigDecimal totalPurchasesTaxable = BigDecimal.ZERO;
        BigDecimal totalPurchasesExempt = BigDecimal.ZERO;
        BigDecimal vatDebit = BigDecimal.ZERO;
        BigDecimal vatCredit = BigDecimal.ZERO;
        BigDecimal payrollTaxWithholding = BigDecimal.ZERO;
        List<String> evidenceIds = new ArrayList<>();

        for (AccountingEntry entry : entries) {
            LocalDate entryDate = entry.getEntryDate();

            // Filter by period
            if (entryDate.isBefore(start) || entryDate.isAfter(end)) {
                continue;
            }
            // El asiento de cierre salda las cuentas de resultado: no es una venta ni una compra,
            // y si se contara dejaría en cero las ventas del mes cerrado.
            if (entry.getType() == com.casrusil.siierpai.modules.accounting.domain.model.EntryType.CLOSING) {
                continue;
            }
            String evidence = String.format("Date: %s | Desc: %s | Ref: %s %s | ID: %s",
                    entryDate,
                    entry.getDescription(),
                    entry.getReferenceType() != null ? entry.getReferenceType() : "N/A",
                    entry.getReferenceId() != null ? entry.getReferenceId() : "N/A",
                    entry.getId());
            evidenceIds.add(evidence);

            // Process each line in the entry
            for (AccountingEntryLine line : entry.getLines()) {
                String accountCode = line.accountCode();

                if (accountCode.equals(RETENCION_IMPUESTO_UNICO)) {
                    // Impuesto único retenido en la centralización de remuneraciones del mes (código 48).
                    // El pago del F29 (cargo a la cuenta) no resta: es la retención del período.
                    if (PAYROLL_REFERENCE.equals(entry.getReferenceType())) {
                        payrollTaxWithholding = payrollTaxWithholding.add(line.credit()).subtract(line.debit());
                    }
                    continue;
                }

                if (accountCode.equals(IVA_DEBITO_FISCAL)) {
                    // VAT collected on sales (Liability: Credit + / Debit -)
                    // If IS_DEBIT (NC), subtract.
                    vatDebit = vatDebit.add(line.credit()).subtract(line.debit());

                } else if (accountCode.equals(IVA_CREDITO_FISCAL)) {
                    // VAT paid on purchases (Asset: Debit + / Credit -)
                    // If IS_CREDIT (NC), subtract.
                    vatCredit = vatCredit.add(line.debit()).subtract(line.credit());

                } else if (accountCode.startsWith("4")) {
                    // CLASS 4: REVENUE (INGRESOS) (Credit + / Debit -)
                    if (accountCode.equals(VENTAS_EXENTAS)) {
                        totalSalesExempt = totalSalesExempt.add(line.credit()).subtract(line.debit());
                    } else {
                        totalSalesTaxable = totalSalesTaxable.add(line.credit()).subtract(line.debit());
                    }

                } else if (accountCode.startsWith("5") && !PAYROLL_REFERENCE.equals(entry.getReferenceType())
                        && !COST_OF_SALES_REFERENCE.equals(entry.getReferenceType())) {
                    // Las remuneraciones y el costo de ventas (traspaso desde existencias) no son compras.
                    // CLASS 5: EXPENSES (GASTOS) (Debit + / Credit -)
                    totalPurchasesTaxable = totalPurchasesTaxable.add(line.debit()).subtract(line.credit());
                }
            }
        }

        // --- PROPORTIONAL IVA LOGIC (Ley de IVA Art. 43) ---
        BigDecimal factorProporcionalidad = BigDecimal.ONE;
        if (totalSalesExempt.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal totalVentas = totalSalesTaxable.add(totalSalesExempt);
            if (totalVentas.compareTo(BigDecimal.ZERO) > 0) {
                factorProporcionalidad = totalSalesTaxable.divide(totalVentas, 4, RoundingMode.HALF_UP);
            }
        }
        
        // El crédito fiscal utilizable se castiga según el factor
        BigDecimal usableVatCredit = vatCredit.multiply(factorProporcionalidad).setScale(0, RoundingMode.HALF_UP);

        // Calculate net VAT payable
        BigDecimal vatPayable = vatDebit.subtract(usableVatCredit);

        // Fetch Tax Parameters
        // Tasa legal de retención de honorarios del año del período (Ley 21.133).
        BigDecimal bheRate = com.casrusil.siierpai.modules.fees.domain.util.RetentionRateCalculator
                .getPercent(java.time.Year.of(period.getYear()));

        // Sum Fee Retentions for the period
        List<FeeReceipt> fees = feeReceiptRepository.findByCompanyIdAndIssueDateBetween(companyId, start, end);
        BigDecimal feeWithholding = fees.stream()
                .map(FeeReceipt::getRetentionAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // Calculate final total to pay
        BigDecimal vatToPay = vatPayable.max(BigDecimal.ZERO);
        BigDecimal recoverable = vatPayable.min(BigDecimal.ZERO).abs();
        BigDecimal singleTax = payrollTaxWithholding.max(BigDecimal.ZERO);

        // PPM (art. 84 LIR): tasa de la empresa sobre los ingresos brutos del mes, afectos y exentos,
        // netos de notas de crédito. Sin tasa fijada por el contador se usa la legal del régimen
        // (Pro Pyme General: 0,125 % entre ago-2025 y dic-2027, Circular SII 53/2025). La ley usa
        // ingresos percibidos en Pro Pyme; aquí se toman los facturados en el mes (devengados).
        BigDecimal ppmRate = taxSettingsService.get(companyId).ppmRateFor(period);
        BigDecimal ppmBase = totalSalesTaxable.add(totalSalesExempt).max(BigDecimal.ZERO);
        BigDecimal ppmAmount = ppmBase.multiply(ppmRate)
                .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP);

        BigDecimal totalPayable = vatToPay.add(feeWithholding).add(singleTax).add(ppmAmount);

        // Generar detalle de líneas SII
        List<F29Report.F29Line> details = new ArrayList<>();

        // Débitos (Ventas)
        if (vatDebit.compareTo(BigDecimal.ZERO) > 0) {
            // Code 538: Débito Fiscal IVA
            details.add(new F29Report.F29Line("538", "Débito Fiscal IVA", vatDebit));
        }
        // El código 503 del F29 es la CANTIDAD de facturas emitidas, no el neto (instrucciones SII del
        // F29): las ventas netas del mes se informan en la base del PPM (código 563).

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
        if (singleTax.compareTo(BigDecimal.ZERO) > 0) {
            details.add(new F29Report.F29Line("48", "Impuesto Único de Segunda Categoría (remuneraciones)", singleTax));
        }
        if (ppmBase.compareTo(BigDecimal.ZERO) > 0) {
            details.add(new F29Report.F29Line("563", "Base imponible PPM (ingresos brutos)", ppmBase));
            details.add(new F29Report.F29Line("115", "Tasa PPM (%)", ppmRate));
            details.add(new F29Report.F29Line("62", "PPM neto determinado", ppmAmount));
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
                singleTax,
                ppmBase,
                ppmRate,
                ppmAmount);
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
