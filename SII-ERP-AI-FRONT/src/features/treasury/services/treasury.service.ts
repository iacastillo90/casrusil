import { api } from '@/lib/api';

export interface AiForecastReport {
    currentLiquidity: number;
    predictedLiquidity: number;
    trend: 'POSITIVE' | 'NEGATIVE';
    riskAlerts: string[];
    dailyForecast: { date: string, estimatedAmount: number }[];
}

export const treasuryService = {
    getAiForecast: async (days: number = 30): Promise<AiForecastReport> => {
        const response = await api.get(`/treasury/ai-forecast?days=${days}`);
        return response.data;
    },
    /**
     * Valores del día en pesos (dólar observado, UF y UTM) desde los indicadores del backend.
     * Antes llamaba a una ruta que no existe y mostraba valores inventados; un valor que no llegó
     * queda fuera del resultado para que la pantalla diga que no está disponible.
     */
    getExchangeRates: async (): Promise<Record<string, number>> => {
        const { data } = await api.get<{ uf?: number; usd?: number; utm?: number }>('/integration/indicators/today');
        const rates: Record<string, number> = {};
        if (Number(data.usd) > 0) rates.USD_CLP = Number(data.usd);
        if (Number(data.uf) > 0) rates.UF_CLP = Number(data.uf);
        if (Number(data.utm) > 0) rates.UTM_CLP = Number(data.utm);
        return rates;
    }
};
