import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { invoiceDraftService, UpdateInvoiceDraftRequest } from '../services/invoiceDraft.service';

export const useInvoiceDrafts = () =>
    useQuery({ queryKey: ['invoice-drafts'], queryFn: invoiceDraftService.list });

export const useInvoiceDraft = (id: string | null) =>
    useQuery({
        queryKey: ['invoice-drafts', id],
        queryFn: () => invoiceDraftService.get(id as string),
        enabled: !!id,
    });

export const useUpdateInvoiceDraft = () => {
    const queryClient = useQueryClient();
    return useMutation({
        mutationFn: ({ id, body }: { id: string; body: UpdateInvoiceDraftRequest }) => invoiceDraftService.update(id, body),
        onSuccess: () => queryClient.invalidateQueries({ queryKey: ['invoice-drafts'] }),
    });
};

export const useDiscardInvoiceDraft = () => {
    const queryClient = useQueryClient();
    return useMutation({
        mutationFn: (id: string) => invoiceDraftService.discard(id),
        onSuccess: () => queryClient.invalidateQueries({ queryKey: ['invoice-drafts'] }),
    });
};
