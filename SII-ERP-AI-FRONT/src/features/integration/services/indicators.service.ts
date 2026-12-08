import api from '@/lib/axios';

/**
 * `GET /integration/indicators/today` (B24). Los valores son `null` cuando no
 * hay dato: el backend ya no inventa valores de respaldo.
 */
export interface EconomicIndicators {
    uf: number | null;
    utm: number | null;
    usd: number | null;
    /** ACTUALIZADO, ULTIMO_CONOCIDO o NO_DISPONIBLE. */
    status?: 'ACTUALIZADO' | 'ULTIMO_CONOCIDO' | 'NO_DISPONIBLE' | string;
    source?: string | null;
    /** Fecha del valor según la fuente (yyyy-MM-dd). */
    date?: string | null;
    fetchedAt?: string | null;
    /** Explicación en español cuando no está actualizado. */
    message?: string | null;
}

export const indicatorsService = {
    /**
     * Indicadores económicos del día (UF, UTM, USD).
     * Fuente: backend `GET /api/v1/integration/indicators/today`.
     */
    getIndicators: async (): Promise<EconomicIndicators> => {
        const { data } = await api.get<EconomicIndicators>('/integration/indicators/today');
        return data;
    },

    /**
     * Alias explícito de `getIndicators` para el widget del layout.
     */
    getTodayIndicators: async (): Promise<EconomicIndicators> => {
        const { data } = await api.get<EconomicIndicators>('/integration/indicators/today');
        return data;
    },
};
