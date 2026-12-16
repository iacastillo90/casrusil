import api from '@/lib/axios';
import type { ImportResult } from '@/lib/importResult';

/**
 * Boleta de Honorarios Electrónica (BHE) recibida.
 */
export interface Fee {
    id: string;
    folio: number;
    issuerRut: string;
    issuerName: string;
    issueDate: string;
    grossAmount: number;
    retentionAmount: number;
    netAmount: number;
    status: string;
}

export interface GetFeesParams {
    year?: number;
}

export const feeService = {
    /**
     * Lista las boletas de honorarios de la empresa.
     */
    getFees: async (params: GetFeesParams): Promise<Fee[]> => {
        const { data } = await api.get<Fee[]>('/fees', { params });
        return data ?? [];
    },

    /**
     * Sube el registro de boletas de honorarios recibidas que descarga el SII (CSV separado por punto y coma).
     * Las boletas que ya existen se omiten, así que se puede volver a subir el mismo archivo.
     */
    importFees: async (file: File): Promise<ImportResult> => {
        const formData = new FormData();
        formData.append('file', file);
        const { data } = await api.post<ImportResult>('/fees/import', formData, {
            headers: { 'Content-Type': 'multipart/form-data' },
        });
        return data;
    },
};
