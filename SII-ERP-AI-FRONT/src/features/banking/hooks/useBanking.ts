import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { bankingService, ConnectBankRequest } from '../services/banking.service';

export const useBankConnections = () => {
    return useQuery({
        queryKey: ['bank-connections'],
        queryFn: bankingService.getConnections
    });
};

export const useConnectBank = () => {
    const queryClient = useQueryClient();
    return useMutation({
        mutationFn: (data: ConnectBankRequest) => bankingService.connectBank(data),
        onSuccess: () => {
            queryClient.invalidateQueries({ queryKey: ['bank-connections'] });
        }
    });
};

export const useBankTransactions = () => {
    return useQuery({
        queryKey: ['bank-transactions'],
        queryFn: bankingService.getTransactions
    });
};

export const useSyncBankTransactions = () => {
    const queryClient = useQueryClient();
    return useMutation({
        mutationFn: () => bankingService.syncTransactions(),
        onSuccess: () => {
            queryClient.invalidateQueries({ queryKey: ['bank-transactions'] });
        }
    });
};

export const useImportStatement = () => {
    const queryClient = useQueryClient();
    return useMutation({
        mutationFn: (input: { file: File; bankName: string; accountNumber: string }) =>
            bankingService.importStatement(input.file, input.bankName, input.accountNumber),
        onSuccess: () => {
            queryClient.invalidateQueries({ queryKey: ['bank-transactions'] });
        }
    });
};

export const useBankMatches = (id: string | null) => {
    return useQuery({
        queryKey: ['bank-matches', id],
        queryFn: () => bankingService.getMatches(id as string),
        enabled: !!id,
    });
};

export const useReconcileTransaction = () => {
    const queryClient = useQueryClient();
    return useMutation({
        mutationFn: (input: string | { id: string; accountingEntryId?: string }) =>
            typeof input === 'string'
                ? bankingService.reconcileTransaction(input)
                : bankingService.reconcileTransaction(input.id, input.accountingEntryId),
        onSuccess: () => {
            queryClient.invalidateQueries({ queryKey: ['bank-transactions'] });
        }
    });
};

export const useIgnoreTransaction = () => {
    const queryClient = useQueryClient();
    return useMutation({
        mutationFn: (id: string) => bankingService.ignoreTransaction(id),
        onSuccess: () => {
            queryClient.invalidateQueries({ queryKey: ['bank-transactions'] });
        }
    });
};
