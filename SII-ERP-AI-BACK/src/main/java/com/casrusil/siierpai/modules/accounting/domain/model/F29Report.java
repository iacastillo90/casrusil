package com.casrusil.siierpai.modules.accounting.domain.model;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

/**
 * Enhanced F29 Report with all required fields for Chilean VAT declaration.
 */
public record F29Report(
        YearMonth period,
        BigDecimal totalSalesTaxable,
        BigDecimal totalSalesExempt,
        BigDecimal totalPurchasesTaxable,
        BigDecimal totalPurchasesExempt,
        BigDecimal vatDebit,
        BigDecimal vatCredit,
        BigDecimal vatPayable,
        BigDecimal vatRecoverable,
        BigDecimal feeWithholding,
        BigDecimal totalPayable,
        List<F29Line> details,
        List<String> evidenceIds,
        /** PPM del mes (código 062): tasa del perfil tributario × base. 0 si no hay perfil o tasa. */
        BigDecimal ppmAmount,
        /** Tasa PPM aplicada, como fracción (0.0025 = 0,25%). null si la empresa no tiene perfil tributario. */
        BigDecimal ppmRate,
        /** Advertencias del cálculo (p. ej. "sin perfil tributario: no se calculó PPM"). */
        List<String> warnings) {

    /**
     * Constructor sin PPM (compatibilidad con los llamadores anteriores al código 062).
     */
    public F29Report(YearMonth period, BigDecimal totalSalesTaxable, BigDecimal totalSalesExempt,
            BigDecimal totalPurchasesTaxable, BigDecimal totalPurchasesExempt, BigDecimal vatDebit,
            BigDecimal vatCredit, BigDecimal vatPayable, BigDecimal vatRecoverable, BigDecimal feeWithholding,
            BigDecimal totalPayable, List<F29Line> details, List<String> evidenceIds) {
        this(period, totalSalesTaxable, totalSalesExempt, totalPurchasesTaxable, totalPurchasesExempt, vatDebit,
                vatCredit, vatPayable, vatRecoverable, feeWithholding, totalPayable, details, evidenceIds,
                BigDecimal.ZERO, null, List.of());
    }

    public F29Report {
        if (ppmAmount == null) {
            ppmAmount = BigDecimal.ZERO;
        }
        if (warnings == null) {
            warnings = List.of();
        }
        if (vatPayable == null) {
            BigDecimal net = vatDebit.subtract(vatCredit);
            vatPayable = net.max(BigDecimal.ZERO);
            vatRecoverable = net.min(BigDecimal.ZERO).abs();
        } else if (vatRecoverable == null) {
            // If vatPayable was provided but recoverable wasn't?
            // Usually this constructor is called with all fields or compacted.
            // Let's ensure recoverable is not null if we can infer it.
            vatRecoverable = BigDecimal.ZERO;
        }

        if (feeWithholding == null) {
            feeWithholding = BigDecimal.ZERO;
        }
        if (totalPayable == null) {
            totalPayable = vatPayable.add(feeWithholding).add(ppmAmount).subtract(vatRecoverable);
            if (totalPayable.compareTo(BigDecimal.ZERO) < 0)
                totalPayable = BigDecimal.ZERO;
        }
    }

    public BigDecimal getTotalSales() {
        return totalSalesTaxable.add(totalSalesExempt);
    }

    public BigDecimal getTotalPurchases() {
        return totalPurchasesTaxable.add(totalPurchasesExempt);
    }

    public record F29Line(String code, String description, BigDecimal amount) {
    }
}
