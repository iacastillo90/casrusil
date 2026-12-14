import type { CashMovementType } from '../utils/cash-movement';
import { api } from '@/lib/api';

/** Punto diario de la proyección (B17 de #56): saldo, cobros y pagos que vencen ese día. */
export interface ForecastPoint {
    date: string;
    estimatedAmount: number;
    inflows: number;
    outflows: number;
}

/**
 * `GET /treasury/ai-forecast` (#56, B17): sale del saldo real de Caja y Banco y
 * de los documentos abiertos con vencimiento. `dataAvailable=false` = no hay
 * datos para proyectar (se muestra `message`).
 */
export interface AiForecastReport {
    currentLiquidity: number;
    predictedLiquidity: number;
    trend: 'POSITIVE' | 'NEGATIVE';
    riskAlerts: string[];
    dailyForecast: ForecastPoint[];
    dataAvailable?: boolean;
    simulated?: boolean;
    message?: string | null;
    source?: string | null;
    expectedInflows?: number;
    expectedOutflows?: number;
    overdueReceivables?: number;
    overduePayables?: number;
    documentsBeyondHorizon?: number;
    /**
     * B34 (H1): documentos emitidos sin asiento (p. ej. aún no aceptados por el
     * SII). Se muestran aparte, "sin contabilizar", y NO se suman al saldo.
     */
    unpostedReceivables?: number | null;
    unpostedPayables?: number | null;
    /** Cantidad de documentos sin contabilizar (o su lista, según el backend). */
    unpostedDocuments?: number | unknown[] | null;
}

export interface CashEntry {
    id: string;
    date: string;
    description: string;
    amount: number;
    reference?: string | null;
    category?: string | null;
    currency?: string;
    exchangeRate?: number;
    /** TRASPASO_BANCO, INGRESO o EGRESO; null en los movimientos anteriores al campo. */
    type?: CashMovementType | null;
}

export interface CreateCashEntryRequest {
    date: string;
    description: string;
    amount: number;
    reference?: string | null;
    category?: string | null;
    currency?: string;
    exchangeRate?: number;
    /** Sin tipo, el backend lo deduce del signo (positivo = INGRESO, negativo = EGRESO). */
    type?: CashMovementType;
}

export const treasuryService = {
    getAiForecast: async (days: number = 30): Promise<AiForecastReport> => {
        const response = await api.get(`/treasury/ai-forecast?days=${days}`);
        return response.data;
    },
    getCashEntries: async (): Promise<CashEntry[]> => {
        const response = await api.get('/treasury/cash-entries');
        return response.data ?? [];
    },
    createCashEntry: async (payload: CreateCashEntryRequest): Promise<void> => {
        await api.post('/treasury/cash-entries', payload);
    },
    getExchangeRates: async (): Promise<Record<string, number>> => {
        try {
            const response = await api.get(`/treasury/exchange-rates`);
            return response.data;
        } catch {
            return { 'USD_CLP': 945.50, 'EUR_CLP': 1020.30, 'UF_CLP': 37500.20 };
        }
    }
};
