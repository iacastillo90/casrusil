import { useMutation, useQuery } from '@tanstack/react-query';
import api from '@/lib/axios';
import { accountingService } from '@/features/accounting/services/accounting.service';

export interface ReportItem {
    date: string;
    description: string;
    amount: number;
}

export type ReportType = 'sales' | 'purchases' | 'balance';

export interface InvoiceApiResponse {
    folio?: number | string;
    date?: string;
    issuerRut?: string;
    receiverRut?: string;
    /** Razón social de la contraparte (la del proveedor en una compra, la del cliente en una venta). */
    businessName?: string;
    totalAmount?: number;
    transactionType?: 'SALE' | 'PURCHASE';
}

/**
 * RUT y nombre de la contraparte del libro. En una compra la contraparte es el
 * emisor (el proveedor); en una venta, el receptor. Antes el libro de compras
 * mostraba `receiverRut`, que en una compra es la propia empresa (F30).
 */
export function counterpartOf(invoice: InvoiceApiResponse): { rut: string; name: string } {
    const purchase = invoice.transactionType === 'PURCHASE';
    return {
        rut: (purchase ? invoice.issuerRut : invoice.receiverRut) ?? '',
        name: invoice.businessName?.trim() ?? '',
    };
}

export function toReportItem(invoice: InvoiceApiResponse): ReportItem {
    const purchase = invoice.transactionType === 'PURCHASE';
    const { rut, name } = counterpartOf(invoice);
    const counterpart = [rut, name].filter(Boolean).join(' ');
    return {
        date: invoice.date ?? '',
        description: `${purchase ? 'Compra' : 'Venta'} folio #${invoice.folio ?? 'S/N'}${
            counterpart ? ` — ${counterpart}` : ''
        }`,
        amount: Number(invoice.totalAmount ?? 0),
    };
}

const fetchInvoices = async (kind: 'SALE' | 'PURCHASE'): Promise<ReportItem[]> => {
    const { data } = await api.get<InvoiceApiResponse[]>('/invoices');
    return (data ?? [])
        .filter((invoice) =>
            kind === 'PURCHASE'
                ? invoice.transactionType === 'PURCHASE'
                : invoice.transactionType !== 'PURCHASE',
        )
        .map(toReportItem);
};

/**
 * Datos de los reportes descargables. Cada tipo se consulta solo cuando está
 * seleccionado; el balance usa el reporte real del backend.
 */
export const useReports = (reportType: ReportType) => {
    const sales = useQuery({
        queryKey: ['reports', 'sales'],
        queryFn: () => fetchInvoices('SALE'),
        enabled: reportType === 'sales',
    });

    const purchases = useQuery({
        queryKey: ['reports', 'purchases'],
        queryFn: () => fetchInvoices('PURCHASE'),
        enabled: reportType === 'purchases',
    });

    const balance = useQuery({
        queryKey: ['reports', 'balance'],
        queryFn: async (): Promise<ReportItem[]> => {
            const sheet = await accountingService.getBalanceSheet(new Date());
            return [
                { date: sheet.date, description: 'Total activos', amount: sheet.totalAssets },
                { date: sheet.date, description: 'Total pasivos', amount: sheet.totalLiabilities },
                { date: sheet.date, description: 'Patrimonio', amount: sheet.totalEquity },
            ];
        },
        enabled: reportType === 'balance',
    });

    const active =
        reportType === 'sales' ? sales : reportType === 'purchases' ? purchases : balance;

    const downloadExcel = useMutation({
        mutationFn: async () => {
            const response = await api.get('/reports/sales/excel', { responseType: 'blob' });
            const url = window.URL.createObjectURL(new Blob([response.data]));
            const link = document.createElement('a');
            link.href = url;
            link.setAttribute('download', 'libro_ventas.xlsx');
            document.body.appendChild(link);
            link.click();
            link.remove();
            window.URL.revokeObjectURL(url);
        },
    });

    return {
        data: active.data ?? [],
        isLoading: active.isLoading,
        error: active.error,
        refetch: active.refetch,
        isFetching: active.isFetching,
        downloadExcel,
    };
};
