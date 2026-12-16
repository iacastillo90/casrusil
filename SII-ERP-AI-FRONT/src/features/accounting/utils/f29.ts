/**
 * Respuesta de GET /accounting/f29 (F29Report del backend). Los montos llegan como números.
 */
export interface F29ApiResponse {
    period?: string | number[];
    totalSalesTaxable?: number;
    totalSalesExempt?: number;
    totalPurchasesTaxable?: number;
    totalPurchasesExempt?: number;
    vatDebit?: number;
    vatCredit?: number;
    vatPayable?: number;
    vatRecoverable?: number;
    feeWithholding?: number;
    payrollTaxWithholding?: number;
    totalPayable?: number;
    ppmBase?: number;
    ppmRate?: number;
    ppmAmount?: number;
    details?: { code: string; description: string; amount: number }[];
}

/** Vista del F29 con los códigos del formulario que calcula el backend. */
export interface F29PreviewData {
    period: string;
    taxableSales: number;
    exemptSales: number;
    taxablePurchases: number;
    exemptPurchases: number;
    vatDebit: number;
    vatCredit: number;
    /** Código 89: IVA determinado a pagar. */
    vatPayable: number;
    /** Código 77: remanente de crédito fiscal para el mes siguiente. */
    vatRecoverable: number;
    /** Código 151: retención de honorarios. */
    feeWithholding: number;
    /** Código 48: impuesto único de segunda categoría retenido en remuneraciones. */
    payrollTaxWithholding: number;
    /** Código 563: base del PPM (ingresos brutos del mes). */
    ppmBase: number;
    /** Código 115: tasa del PPM, en %. */
    ppmRate: number;
    /** Código 62: PPM neto determinado. */
    ppmAmount: number;
    /** Código 91: total a pagar. */
    totalPayable: number;
    details: { code: string; description: string; amount: number }[];
}

const n = (value: unknown): number => {
    const parsed = Number(value);
    return Number.isFinite(parsed) ? parsed : 0;
};

export function toF29Preview(data: F29ApiResponse, period: string): F29PreviewData {
    return {
        period,
        taxableSales: n(data.totalSalesTaxable),
        exemptSales: n(data.totalSalesExempt),
        taxablePurchases: n(data.totalPurchasesTaxable),
        exemptPurchases: n(data.totalPurchasesExempt),
        vatDebit: n(data.vatDebit),
        vatCredit: n(data.vatCredit),
        vatPayable: n(data.vatPayable),
        vatRecoverable: n(data.vatRecoverable),
        feeWithholding: n(data.feeWithholding),
        payrollTaxWithholding: n(data.payrollTaxWithholding),
        ppmBase: n(data.ppmBase),
        ppmRate: n(data.ppmRate),
        ppmAmount: n(data.ppmAmount),
        totalPayable: n(data.totalPayable),
        details: (data.details ?? []).map((d) => ({ code: d.code, description: d.description, amount: n(d.amount) })),
    };
}

/**
 * Conciliación de IVA del período: débito menos crédito. El PPM se declara aparte (códigos 563, 115
 * y 62) y no entra en esta diferencia, así que aquí va en cero.
 */
export function toTaxReconciliation(data: F29ApiResponse, period: string) {
    const vatDebit = n(data.vatDebit);
    const vatCredit = n(data.vatCredit);
    const difference = vatDebit - vatCredit;
    return {
        period,
        vatDebit,
        vatCredit,
        ppmDebit: 0,
        ppmCredit: 0,
        difference,
        status: (difference === 0 ? 'RESOLVED' : difference < 0 ? 'OVERPAID' : 'PENDING') as
            'RESOLVED' | 'PENDING' | 'OVERPAID',
        taxableSales: n(data.totalSalesTaxable),
        taxablePurchases: n(data.totalPurchasesTaxable),
    };
}
