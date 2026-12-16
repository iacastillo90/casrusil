import { api } from '@/lib/api';

/** Activo fijo tal como lo entrega GET /fixed-assets. Montos en pesos. */
export interface FixedAsset {
    id: string;
    name: string;
    /** Tipo de bien: VEHICLE, IT, FURNITURE, MACHINERY, INSTALLATIONS, TOOLS u otro. */
    category: string;
    purchaseValue: number;
    purchaseDate: string;
    currentResidualValue: number;
    accumulatedDepreciation: number;
    monthlyDepreciation: number;
    /** Vida útil normal en meses. */
    usefulLifeMonths: number;
    /** Meses en que se deprecia (un tercio en la acelerada). */
    effectiveLifeMonths: number;
    depreciationMethod: 'NORMAL' | 'ACELERADA' | 'INSTANTANEA';
    /** Último mes depreciado (AAAA-MM) o null. */
    lastDepreciationPeriod: string | null;
    fullyDepreciated: boolean;
}

export interface RegisterAssetRequest {
    name: string;
    category: string;
    purchaseValue: number;
    purchaseDate: string;
    usefulLifeMonths?: number;
    depreciationMethod?: 'NORMAL' | 'ACELERADA' | 'INSTANTANEA';
}

export interface DepreciationResult {
    period: string;
    assets: number;
    totalAmount: number;
    entryCreated: boolean;
}

export const fixedAssetsService = {
    getAssets: async (): Promise<FixedAsset[]> => {
        const response = await api.get('/fixed-assets');
        return response.data;
    },

    createAsset: async (asset: RegisterAssetRequest): Promise<FixedAsset> => {
        const response = await api.post('/fixed-assets', asset);
        return response.data;
    },

    /** Vida útil normal por tipo de bien (tabla del SII), en meses. */
    getUsefulLifeTable: async (): Promise<Record<string, number>> => {
        const response = await api.get('/fixed-assets/useful-life-table');
        return response.data;
    },

    /** Deprecia el mes indicado (AAAA-MM; por defecto el mes en curso) y registra su asiento. */
    runDepreciation: async (period?: string): Promise<DepreciationResult> => {
        const response = await api.post('/fixed-assets/run-depreciation', null, {
            params: period ? { period } : undefined,
        });
        return response.data;
    },
};
