import api from '@/lib/axios';

export interface CafFolioRange {
    start: number;
    end: number;
}

export interface CafUploadResult {
    folioRange: CafFolioRange;
}

/**
 * Estado de sincronización SII
 */
export interface SiiSyncStatus {
    /** Fecha del último documento llegado desde el SII; null si todavía no llega ninguno. */
    lastSync: string | null;
    /** No hay descarga programada: el backend la manda en null. */
    nextSync: string | null;
    modules: {
        sii: 'SYNCED' | 'PENDING' | 'ERROR';
        caf: 'SYNCED' | 'PENDING' | 'ERROR';
        dte: 'SYNCED' | 'PENDING' | 'ERROR';
    };
    /** Folios disponibles por tipo de documento (33, 34, 61...). */
    folios?: Record<string, number>;
    certificateValidUntil?: string | null;
    /** Qué falta en cada módulo, en palabras simples. */
    details?: Partial<Record<'sii' | 'caf' | 'dte', string>>;
    lastError?: string | null;
}

export interface SiiSyncResult {
    success: boolean;
    period: string;
    purchases: number;
    sales: number;
    message: string;
}

export const siiService = {
    /**
     * Sube un archivo CAF (XML) al backend y devuelve el rango de folios cargado.
     */
    uploadCAF: async (file: File): Promise<CafUploadResult> => {
        const formData = new FormData();
        formData.append('file', file);
        const { data } = await api.post<CafUploadResult>('/sii/caf', formData, {
            headers: { 'Content-Type': 'multipart/form-data' },
        });
        return data;
    },

    /**
     * Obtener estado de sincronización SII
     */
    getSyncStatus: async (): Promise<SiiSyncStatus> => {
        const { data } = await api.get<SiiSyncStatus>('/sii/status');
        return data;
    },

    /**
     * Forzar sincronización SII
     */
    syncSii: async (): Promise<SiiSyncResult> => {
        const { data } = await api.post<SiiSyncResult>('/sii/sync');
        return data;
    },
};