import api from '@/lib/axios';
import type { ImportResult } from '@/lib/importResult';
import type { Invoice } from '../types/invoice.types';

export interface InvoiceListParams {
    page?: number;
    pageSize?: number;
    status?: string;
}

export interface InvoiceListResponse {
    invoices: Invoice[];
    total: number;
    page: number;
    pageSize: number;
}

interface InvoiceApiDto {
    id: string;
    folio: number;
    status: string;
    issuerRut: string;
    receiverRut: string;
    businessName: string;
    date: string;
    dueDate?: string;
    netAmount: number;
    taxAmount: number;
    totalAmount: number;
    transactionType?: 'SALE' | 'PURCHASE';
}

const mapInvoice = (dto: InvoiceApiDto): Invoice => ({
    id: dto.id,
    folio: dto.folio,
    status: dto.status,
    issuerRut: dto.issuerRut,
    recipientRut: dto.receiverRut,
    recipientName: dto.businessName,
    lines: [],
    netAmount: dto.netAmount,
    taxAmount: dto.taxAmount,
    totalAmount: dto.totalAmount,
    issueDate: dto.date,
    dueDate: dto.dueDate,
    transactionType: dto.transactionType,
});

export const invoiceService = {
    /**
     * Lista de facturas de la empresa.
     * El backend devuelve un arreglo plano; se normaliza al modelo del frontend.
     */
    getInvoices: async (params?: InvoiceListParams): Promise<InvoiceListResponse> => {
        const { data } = await api.get<InvoiceApiDto[]>('/invoices', { params });
        const invoices = (data ?? []).map(mapInvoice);

        return {
            invoices,
            total: invoices.length,
            page: params?.page ?? 1,
            pageSize: params?.pageSize ?? invoices.length,
        };
    },

    /**
     * Detalle de una factura por id.
     */
    getInvoice: async (id: string): Promise<Invoice | null> => {
        const { data } = await api.get<InvoiceApiDto | null>(`/invoices/${id}`);
        return data ? mapInvoice(data) : null;
    },

    /**
     * Envía la factura por email al destinatario indicado.
     */
    sendInvoice: async (id: string, email: string): Promise<void> => {
        await api.post(`/invoices/${id}/send`, null, { params: { email } });
    },

    /**
     * Crea una nueva factura.
     */
    createInvoice: async (invoice: Partial<Invoice> & { lines: any[] }): Promise<Invoice> => {
        const { data } = await api.post<InvoiceApiDto>('/invoices', invoice);
        return mapInvoice(data);
    },

    /**
     * Emite una factura de venta. El folio sale del CAF y el emisor de la empresa (backend).
     * Si viene de un borrador, el borrador queda emitido.
     */
    issueInvoice: async (request: IssueInvoiceRequest): Promise<Invoice> => {
        const { data } = await api.post<InvoiceApiDto>('/invoices', request);
        return mapInvoice(data);
    },

    /**
     * Actualiza una factura existente.
     */
    updateInvoice: async (id: string, invoice: Partial<Invoice> & { lines: any[] }): Promise<Invoice> => {
        const { data } = await api.put<InvoiceApiDto>(`/invoices/${id}`, invoice);
        return mapInvoice(data);
    },

    /**
     * Importa el registro de compras o de ventas que descarga el SII (CSV separado por punto y coma).
     */
    importSiiCsv: async (file: File, bookType: 'SALE' | 'PURCHASE'): Promise<ImportResult> => {
        const formData = new FormData();
        formData.append('file', file);
        formData.append('bookType', bookType);
        const { data } = await api.post<ImportResult>('/invoices/import', formData, {
            headers: { 'Content-Type': 'multipart/form-data' },
        });
        return data;
    },
};

/** Cuerpo de POST /invoices tal como lo valida el backend. */
export interface IssueInvoiceRequest {
    tipoDte: number;
    rutReceptor?: string;
    razonSocialReceptor?: string;
    fechaEmision: string;
    montoNeto: number;
    montoIva: number;
    montoTotal: number;
    lines: { description: string; quantity: number; unitPrice: number; totalAmount: number }[];
    draftId?: string;
}

export interface IssueInvoiceForm {
    type: 'FACTURA' | 'BOLETA';
    clientRut: string;
    clientName?: string;
    lines: { description: string; quantity: number; unitPrice: number }[];
}

/** RUT sin puntos ni espacios y con la K en mayúscula (formato que acepta el backend). */
export function normalizeRut(rut: string): string {
    return rut.replace(/[.\s]/g, '').toUpperCase();
}

/** Fecha local en formato AAAA-MM-DD (no UTC: en Chile la noche ya es el día siguiente en UTC). */
export function localIsoDate(date: Date): string {
    const pad = (n: number) => String(n).padStart(2, '0');
    return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

/** Arma la solicitud con montos al peso y el IVA del 19 % sobre el neto, igual que el backend. */
export function buildIssueInvoiceRequest(form: IssueInvoiceForm, today: Date, draftId?: string): IssueInvoiceRequest {
    const lines = form.lines.map((l) => ({
        description: l.description.trim(),
        quantity: Number(l.quantity),
        unitPrice: Number(l.unitPrice),
        totalAmount: Math.round(Number(l.quantity) * Number(l.unitPrice)),
    }));
    const montoNeto = lines.reduce((sum, l) => sum + l.totalAmount, 0);
    const montoIva = Math.round(montoNeto * 0.19);
    const rut = normalizeRut(form.clientRut);
    return {
        tipoDte: form.type === 'BOLETA' ? 39 : 33,
        rutReceptor: rut || undefined,
        razonSocialReceptor: form.clientName?.trim() || undefined,
        fechaEmision: localIsoDate(today),
        montoNeto,
        montoIva,
        montoTotal: montoNeto + montoIva,
        lines,
        ...(draftId ? { draftId } : {}),
    };
}
