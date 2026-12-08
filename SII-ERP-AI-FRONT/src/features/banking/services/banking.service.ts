import { api } from '@/lib/api';

export interface BankConnection {
    id: string;
    companyId: string;
    bankName: string;
    accountNumber: string;
    status: 'ACTIVE' | 'ERROR' | 'DISCONNECTED';
    lastSync: string;
}

export interface BankTransaction {
    id: string;
    companyId: string;
    bankName: string;
    accountNumber: string;
    transactionId: string;
    transactionDate: string;
    description: string;
    amount: number;
    status: 'UNRECONCILED' | 'RECONCILED' | 'IGNORED';
    /** SYNC (banco conectado) o IMPORT (cartola), desde #56. */
    source?: 'SYNC' | 'IMPORT' | string;
    reconciledEntryId?: string | null;
}

/** Resultado de `POST /banking/sync` y `POST /banking/transactions/import`. */
export interface BankImportResult {
    imported: number;
    duplicates: number;
    message?: string | null;
}

/** Asiento de la cuenta Banco candidato a conciliar (`GET /transactions/{id}/matches`). */
export interface BankMatchCandidate {
    entryId: string;
    date: string;
    gloss: string;
    amount: number;
}

export interface ConnectBankRequest {
    bankName: string;
    accountNumber: string;
}

export const bankingService = {
    getConnections: async (): Promise<BankConnection[]> => {
        const response = await api.get('/banking/connections');
        return response.data;
    },
    
    connectBank: async (data: ConnectBankRequest): Promise<BankConnection> => {
        const response = await api.post('/banking/connections', data);
        return response.data;
    },
    
    syncTransactions: async (): Promise<BankImportResult | null> => {
        const response = await api.post<BankImportResult | null>('/banking/sync');
        return response.data ?? null;
    },

    importStatement: async (file: File, bankName: string, accountNumber: string): Promise<BankImportResult> => {
        const form = new FormData();
        form.append('file', file);
        form.append('bankName', bankName);
        form.append('accountNumber', accountNumber);
        const response = await api.post<BankImportResult>('/banking/transactions/import', form);
        return response.data;
    },

    getMatches: async (id: string): Promise<BankMatchCandidate[]> => {
        const response = await api.get<BankMatchCandidate[]>(`/banking/transactions/${id}/matches`);
        return response.data ?? [];
    },

    getTransactions: async (): Promise<BankTransaction[]> => {
        const response = await api.get('/banking/transactions');
        return response.data;
    },
    
    reconcileTransaction: async (id: string, accountingEntryId?: string): Promise<void> => {
        await api.post(
            `/banking/transactions/${id}/reconcile`,
            accountingEntryId ? { accountingEntryId } : undefined,
        );
    },

    ignoreTransaction: async (id: string): Promise<void> => {
        await api.post(`/banking/transactions/${id}/ignore`);
    }
};
