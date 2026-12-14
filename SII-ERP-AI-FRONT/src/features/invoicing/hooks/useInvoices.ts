import { useQuery } from '@tanstack/react-query';
import { httpStatusOf } from '@/lib/api';
import { invoiceService, InvoiceListParams } from '../services/invoice.service';

export const useInvoices = (params?: InvoiceListParams) => {
    return useQuery({
        queryKey: ['invoices', params ?? {}],
        queryFn: () => invoiceService.getInvoices(params),
    });
};

export const useInvoice = (id: string) => {
    return useQuery({
        queryKey: ['invoices', id],
        queryFn: () => invoiceService.getInvoice(id),
        enabled: !!id,
        // Un 4xx (no existe / de otra empresa) no cambia al reintentar.
        retry: (failureCount, error) => {
            const status = httpStatusOf(error);
            return (status === undefined || status >= 500) && failureCount < 2;
        },
    });
};

/** D12: borradores pendientes creados al aceptar cotizaciones. */
export const usePendingInvoiceDrafts = (enabled = true) => {
    return useQuery({
        queryKey: ['invoice-drafts', 'PENDIENTE'],
        queryFn: () => invoiceService.getDrafts('PENDIENTE'),
        enabled,
    });
};
