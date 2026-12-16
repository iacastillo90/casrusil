import api from '@/lib/axios';
import { F29ApiResponse, F29PreviewData, toF29Preview, toTaxReconciliation } from '../utils/f29';

export type TaxRegime = 'PRO_PYME_GENERAL' | 'PRO_PYME_TRANSPARENTE' | 'GENERAL_14A';

/** GET/PUT /accounting/tax-settings: régimen y tasa de PPM con que se calcula el F29. */
export interface TaxSettings {
    regime: TaxRegime;
    regimeLabel: string;
    /** Tasa fijada por el contador, en %; null = tasa legal del régimen. */
    ppmRate: number | null;
    /** Tasa que rige el mes en curso. */
    currentPpmRate: number;
    legalPpmRate: boolean;
    configured: boolean;
    monetaryCorrectionApplicable: boolean;
}

/**
 * Estado de Resultados (Income Statement) para un período.
 */
export interface IncomeStatement {
    totalRevenue: number;
    cogs: number;
    grossProfit: number;
    adminExpenses: number;
    netIncome: number;
    netMargin: number;
}

/**
 * Respuesta del backend (IncomeStatementReportDTO).
 */
interface IncomeStatementApiResponse {
    totalRevenue: number;
    totalCostOfSales: number;
    grossProfit: number;
    totalOperatingExpenses: number;
    netIncome: number;
    netIncomeMargin: number;
}

/**
 * Línea de un asiento contable (partida doble).
 */
export interface AccountingEntryLine {
    id: string;
    accountCode: string;
    accountName: string;
    debit: number;
    credit: number;
}

/**
 * Asiento contable asociado a un documento (ej. factura).
 */
export interface AccountingEntry {
    id: string;
    date: string;
    description: string;
    lines: AccountingEntryLine[];
    totalDebit: number;
    totalCredit: number;
}

/**
 * Evento de trazabilidad/auditoría de un documento.
 */
export interface AuditTrailEntry {
    id: string;
    timestamp: string;
    action: string;
    user: string;
    detail?: string;
}

/** Cuenta del balance con su saldo (signo natural: deudor en activo, acreedor en pasivo y patrimonio). */
export interface BalanceLine {
    code: string;
    name: string;
    type: 'ASSET' | 'LIABILITY' | 'EQUITY';
    balance: number;
}

export interface BalanceSheet {
    date?: string;
    totalAssets: number;
    totalLiabilities: number;
    totalEquity: number;
    isBalanced?: boolean;
    /** Cuentas con saldo; el árbol del balance se arma con ellas. */
    lines?: BalanceLine[];
}

/**
 * Nodo del árbol de cuentas para Balance Sheet
 */
export interface AccountNode {
    code: string;
    name: string;
    type: 'ASSET' | 'LIABILITY' | 'EQUITY' | 'REVENUE' | 'EXPENSE';
    children?: AccountNode[];
    balance?: number;
    isLeaf: boolean;
}

interface AccountingEntryLineApiDto {
    accountCode: string;
    accountName: string;
    debit: number;
    credit: number;
}

interface AccountingEntryApiDto {
    id: string;
    entryDate: string;
    description: string;
    lines: AccountingEntryLineApiDto[];
}

const mapAccountingEntry = (entry: AccountingEntryApiDto): AccountingEntry => {
    const lines = (entry.lines ?? []).map((line, index) => ({
        id: `${entry.id}-${index}`,
        accountCode: line.accountCode,
        accountName: line.accountName,
        debit: Number(line.debit ?? 0),
        credit: Number(line.credit ?? 0),
    }));

    return {
        id: entry.id,
        date: entry.entryDate,
        description: entry.description,
        lines,
        totalDebit: lines.reduce((sum, line) => sum + line.debit, 0),
        totalCredit: lines.reduce((sum, line) => sum + line.credit, 0),
    };
};

const toIsoDate = (date: Date) => {
    const year = date.getFullYear();
    const month = String(date.getMonth() + 1).padStart(2, '0');
    const day = String(date.getDate()).padStart(2, '0');
    return `${year}-${month}-${day}`;
};

/**
 * Conciliación tributaria para impuestos (IVA, PPM, etc.)
 */
export interface TaxReconciliation {
    period: string;
    vatDebit: number;      // IVA débito
    vatCredit: number;     // IVA crédito
    ppmDebit: number;      // PPM débito
    ppmCredit: number;     // PPM crédito
    difference: number;    // Diferencia
    status: 'RESOLVED' | 'PENDING' | 'OVERPAID';
    taxableSales: number;
    taxablePurchases: number;
}

export type { F29PreviewData };


export const accountingService = {
    /**
     * Estado de resultados para el rango [from, to].
     */
    getIncomeStatement: async (from: Date, to: Date): Promise<IncomeStatement> => {
        const { data } = await api.get<IncomeStatementApiResponse>(
            '/reports/income-statement',
            { params: { from: toIsoDate(from), to: toIsoDate(to) } },
        );

        return {
            totalRevenue: data.totalRevenue ?? 0,
            cogs: data.totalCostOfSales ?? 0,
            grossProfit: data.grossProfit ?? 0,
            adminExpenses: data.totalOperatingExpenses ?? 0,
            netIncome: data.netIncome ?? 0,
            netMargin: data.netIncomeMargin ?? 0,
        };
    },

    /**
     * Asiento contable generado por una factura.
     */
    getInvoiceAccountingEntry: async (id: string): Promise<AccountingEntry | null> => {
        const { data } = await api.get<AccountingEntryApiDto[]>(`/accounting/entries/by-invoice/${id}`);
        const first = data?.[0];
        return first ? mapAccountingEntry(first) : null;
    },

    /**
     * Trazabilidad/auditoría de una factura.
     */
    getInvoiceAuditTrail: async (id: string): Promise<AuditTrailEntry[]> => {
        const { data } = await api.get<AuditTrailEntry[]>(`/invoices/${id}/audit-trail`);
        return data ?? [];
    },

    getBalanceSheet: async (dateTo: Date): Promise<BalanceSheet> => {
        const { data } = await api.get<BalanceSheet>('/accounting/balance-sheet', {
            params: { date: toIsoDate(dateTo) },
        });
        return data;
    },

    /**
     * Conciliación de impuestos para un período
     */
    getTaxReconciliation: async (period: string): Promise<TaxReconciliation> => {
        const { data } = await api.get<F29ApiResponse>('/accounting/f29', { params: { period } });
        return toTaxReconciliation(data, period);
    },

    /**
     * Libro diario: asientos entre dos fechas (inclusive), ordenados por fecha.
     */
    getJournalEntries: async (from: Date, to: Date): Promise<AccountingEntry[]> => {
        const { data } = await api.get<AccountingEntryApiDto[]>('/accounting/entries', {
            params: { from: toIsoDate(from), to: toIsoDate(to) },
        });
        return (data ?? []).map(mapAccountingEntry);
    },

    /**
     * Vista previa de F29
     */
    getF29Preview: async (period: string): Promise<F29PreviewData> => {
        const { data } = await api.get<F29ApiResponse>('/accounting/f29', { params: { period } });
        return toF29Preview(data, period);
    },

    /** Régimen tributario y tasa de PPM de la empresa. */
    getTaxSettings: async (): Promise<TaxSettings> => {
        const { data } = await api.get<TaxSettings>('/accounting/tax-settings');
        return data;
    },

    /** Guarda el régimen; ppmRate null vuelve a la tasa legal. */
    updateTaxSettings: async (regime: TaxRegime, ppmRate: number | null): Promise<TaxSettings> => {
        const { data } = await api.put<TaxSettings>('/accounting/tax-settings', { regime, ppmRate });
        return data;
    },

};
