import { useMutation, useQuery } from '@tanstack/react-query';
import api from '@/lib/axios';
import { accountingService } from '@/features/accounting/services/accounting.service';
import { useAuthStore } from '@/features/auth/stores/auth.store';
import { saleCounterpartyName } from '@/features/invoicing/services/invoice.service';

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
    /**
     * Cambia según el origen (B11): en un documento emitido aquí es la razón
     * social del EMISOR (la propia empresa); en uno importado, la contraparte.
     */
    businessName?: string;
    /** Razón social del receptor: el cliente de una venta emitida aquí. */
    receiverName?: string | null;
    origin?: string | null;
    ownEmission?: boolean;
    totalAmount?: number;
    transactionType?: 'SALE' | 'PURCHASE';
}

/** Razón social de la empresa de la sesión (para no mostrarla como contraparte). */
const ownCompanyName = (): string => {
    const { companyId, companies } = useAuthStore.getState();
    const company = companies.find((item) => item.id === companyId) ?? companies[0];
    return company?.razonSocial ?? '';
};

/**
 * RUT y nombre de la contraparte del libro.
 * <ul>
 * <li>Compra: el emisor (el proveedor): `issuerRut` y `businessName` (F30).</li>
 * <li>Venta: el receptor (el cliente): `receiverRut` y `receiverName`; en un
 * documento importado, `businessName` (F41). Antes los emitidos aquí mostraban
 * la razón social de la propia empresa.</li>
 * </ul>
 */
export function counterpartOf(
    invoice: InvoiceApiResponse,
    ownName: string = ownCompanyName(),
): { rut: string; name: string } {
    if (invoice.transactionType === 'PURCHASE') {
        return { rut: invoice.issuerRut ?? '', name: invoice.businessName?.trim() ?? '' };
    }
    return { rut: invoice.receiverRut ?? '', name: saleCounterpartyName(invoice, ownName) };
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
