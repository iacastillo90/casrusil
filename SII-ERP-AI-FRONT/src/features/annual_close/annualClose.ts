import api from '@/lib/axios';

/** Respuesta de POST /annual-close/f22/calculate/{año} (AnnualCloseResponse del backend). */
export interface AnnualCloseResult {
    fiscalYear: number;
    financialResult: number;
    totalAdditions: number;
    totalDeductions: number;
    rli: number;
    calculatedTax: number;
    totalPPM: number;
    taxToPayOrReturn: number;
}

const n = (value: unknown): number => {
    const parsed = Number(value);
    return Number.isFinite(parsed) ? parsed : 0;
};

export function toAnnualCloseResult(data: Partial<Record<keyof AnnualCloseResult, unknown>>, year: number): AnnualCloseResult {
    return {
        fiscalYear: n(data.fiscalYear) || year,
        financialResult: n(data.financialResult),
        totalAdditions: n(data.totalAdditions),
        totalDeductions: n(data.totalDeductions),
        rli: n(data.rli),
        calculatedTax: n(data.calculatedTax),
        totalPPM: n(data.totalPPM),
        taxToPayOrReturn: n(data.taxToPayOrReturn),
    };
}

export async function calculateF22(year: number): Promise<AnnualCloseResult> {
    const { data } = await api.post(`/annual-close/f22/calculate/${year}`);
    return toAnnualCloseResult(data ?? {}, year);
}
