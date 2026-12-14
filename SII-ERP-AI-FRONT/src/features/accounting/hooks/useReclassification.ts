import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import api from '@/lib/axios';

/** Movimiento con saldo pendiente en 4299 o 5299 (`GET /accounting/reclassifications/pending`). */
export interface PendingReclassItem {
    entryId: string;
    date: string;
    description: string;
    accountCode: string;
    referenceType: string | null;
    taxPayerId: string | null;
    taxPayerName: string | null;
    documentType: string | null;
    documentNumber: string | null;
    originalAmount: number;
    reclassifiedAmount: number;
    pendingAmount: number;
    /** El período del movimiento está cerrado: hay que reclasificar con fecha de un período abierto. */
    periodClosed: boolean;
}

/** Resumen de una cuenta transitoria. `balance` es el saldo contable total de la cuenta. */
export interface PendingReclassAccount {
    accountCode: string;
    accountName: string;
    balance: number;
    pendingTotal: number;
    items: PendingReclassItem[];
}

export interface ReclassifyInput {
    sourceEntryId: string;
    sourceAccountCode: string;
    targetAccountCode: string;
    amount: number;
    date?: string;
    description?: string;
}

/** Asiento devuelto por el backend (AccountingEntryApiDto). */
export interface ReclassEntry {
    id: string;
    entryDate: string;
    description: string;
    referenceType: string;
    referenceId: string;
    lines: { accountCode: string; accountName: string; debit: number; credit: number }[];
}

/** Cuenta del plan (`GET /accounting/accounts`). */
export interface ChartAccount {
    code: string;
    name: string;
    type: string;
    active: boolean;
}

export const RECLASS_PENDING_KEY = ['reclassifications', 'pending'] as const;

/** Pendientes de 4299 y 5299 de la empresa de la sesión. */
export const usePendingReclassifications = () =>
    useQuery({
        queryKey: RECLASS_PENDING_KEY,
        queryFn: async () => {
            const { data } = await api.get<PendingReclassAccount[]>('/accounting/reclassifications/pending');
            return data ?? [];
        },
    });

/** Plan de cuentas activo, para elegir la cuenta destino. */
export const useChartAccounts = () =>
    useQuery({
        queryKey: ['chart-accounts'],
        staleTime: 5 * 60_000,
        queryFn: async () => {
            const { data } = await api.get<ChartAccount[]>('/accounting/accounts');
            return (data ?? []).filter((account) => account.active !== false);
        },
    });

/** Lo que cambia una reclasificación: pendientes, libro diario, balance, resultados y reportes. */
const AFFECTED_KEYS = [
    ['reclassifications'],
    ['accounting-entries'],
    ['accounting-entry'],
    ['balance-sheet'],
    ['reports'],
    ['closed-periods'],
];

export const useReclassify = () => {
    const queryClient = useQueryClient();
    return useMutation({
        mutationFn: async (input: ReclassifyInput) => {
            const { data } = await api.post<ReclassEntry>('/accounting/reclassifications', input);
            return data;
        },
        onSettled: () =>
            Promise.all(AFFECTED_KEYS.map((queryKey) => queryClient.invalidateQueries({ queryKey }))),
    });
};

export const useReverseReclassification = () => {
    const queryClient = useQueryClient();
    return useMutation({
        mutationFn: async (entryId: string) => {
            const { data } = await api.post<ReclassEntry>(`/accounting/reclassifications/${entryId}/reverse`);
            return data;
        },
        onSettled: () =>
            Promise.all(AFFECTED_KEYS.map((queryKey) => queryClient.invalidateQueries({ queryKey }))),
    });
};
