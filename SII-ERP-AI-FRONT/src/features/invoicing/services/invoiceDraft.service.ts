import api from "@/lib/axios";

export type InvoiceDraftStatus = 'DRAFT' | 'ISSUED' | 'DISCARDED';

export interface InvoiceDraftLine {
    description: string;
    quantity: number;
    unitPrice: number;
    total?: number;
}

export interface InvoiceDraft {
    id: string;
    sourceType: string;
    sourceId: string | null;
    createdAt: string;
    status: InvoiceDraftStatus;
    receiverRut: string;
    receiverName: string;
    lines: InvoiceDraftLine[];
    netAmount: number;
    taxAmount: number;
    totalAmount: number;
    issuedInvoiceId?: string | null;
}

export interface UpdateInvoiceDraftRequest {
    receiverRut: string;
    receiverName: string;
    lines: InvoiceDraftLine[];
}

/** Borradores de factura: se revisan y editan aquí; nunca se emiten solos. */
export const invoiceDraftService = {
    list: async (): Promise<InvoiceDraft[]> => {
        const { data } = await api.get<InvoiceDraft[]>('/invoice-drafts');
        return data ?? [];
    },
    get: async (id: string): Promise<InvoiceDraft> => {
        const { data } = await api.get<InvoiceDraft>(`/invoice-drafts/${id}`);
        return data;
    },
    update: async (id: string, body: UpdateInvoiceDraftRequest): Promise<InvoiceDraft> => {
        const { data } = await api.put<InvoiceDraft>(`/invoice-drafts/${id}`, {
            ...body,
            lines: body.lines.map(({ description, quantity, unitPrice }) => ({ description, quantity, unitPrice })),
        });
        return data;
    },
    discard: async (id: string): Promise<InvoiceDraft> => {
        const { data } = await api.post<InvoiceDraft>(`/invoice-drafts/${id}/discard`);
        return data;
    },
};

/** Neto, IVA 19 % y total redondeados al peso, igual que el backend. */
export function draftTotals(lines: InvoiceDraftLine[]) {
    const net = lines.reduce((sum, l) => sum + Math.round((Number(l.quantity) || 0) * (Number(l.unitPrice) || 0)), 0);
    const tax = Math.round(net * 0.19);
    return { net, tax, total: net + tax };
}
