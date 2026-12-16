import api from '@/lib/axios';

export interface TrialBalanceRow {
    code: string;
    name: string;
    debits: number;
    credits: number;
    debitBalance: number;
    creditBalance: number;
    assets: number;
    liabilities: number;
    losses: number;
    gains: number;
}

/** Balance tributario de ocho columnas (GET /accounting/trial-balance). */
export interface TrialBalance {
    from: string;
    to: string;
    rows: TrialBalanceRow[];
    totals: Omit<TrialBalanceRow, 'code' | 'name'>;
    result: number;
    balanced: boolean;
}

const n = (value: unknown): number => {
    const parsed = Number(value);
    return Number.isFinite(parsed) ? parsed : 0;
};

const COLUMNS = ['debits', 'credits', 'debitBalance', 'creditBalance', 'assets', 'liabilities', 'losses', 'gains'] as const;

const toAmounts = (raw: Record<string, unknown> | undefined) =>
    Object.fromEntries(COLUMNS.map((c) => [c, n(raw?.[c])])) as Omit<TrialBalanceRow, 'code' | 'name'>;

// eslint-disable-next-line @typescript-eslint/no-explicit-any
export function toTrialBalance(data: any): TrialBalance {
    return {
        from: String(data?.from ?? ''),
        to: String(data?.to ?? ''),
        rows: (data?.rows ?? []).map((r: Record<string, unknown>) => ({
            code: String(r.code ?? ''),
            name: String(r.name ?? ''),
            ...toAmounts(r),
        })),
        totals: toAmounts(data?.totals),
        result: n(data?.result),
        balanced: Boolean(data?.balanced),
    };
}

export async function getTrialBalance(from: string, to: string): Promise<TrialBalance> {
    const { data } = await api.get('/accounting/trial-balance', { params: { from, to } });
    return toTrialBalance(data);
}
