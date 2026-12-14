import api from '@/lib/axios';

export type HealthStatus = 'HEALTHY' | 'WARNING' | 'CRITICAL' | 'INSUFFICIENT_DATA';
export type RiskSeverity = 'LOW' | 'MEDIUM' | 'HIGH' | 'CRITICAL';

export interface RiskFactor {
    description: string;
    severity: RiskSeverity;
}

/** D11: `level` es SIN_DATOS o SIN_PARAMETROS hasta que exista la metodología oficial. */
export interface GreenScore {
    score: number;
    level: string;
    benefits: string[];
    /** Huella de los últimos 6 meses en kg; `null` sin registros. */
    carbonFootprintKg: number | null;
}

export interface CashFlowHealth {
    status: HealthStatus;
    projectedBalance30Days: number;
    runwayEnd: string | null;
    riskFactors: RiskFactor[];
    greenScore: GreenScore;
    offers: unknown[];
    /** B30 (H1): false cuando faltan datos para proyectar; entonces no se muestra $0. */
    dataAvailable?: boolean;
    /** B30 (H1): explicación en español del resultado (o de los datos que faltan). */
    message?: string | null;
    /** B30 (H1): saldo actual de caja y banco, el mismo que /treasury. */
    currentBalance?: number | null;
    /** B30 (H1): saldo mínimo proyectado en los próximos 30 días. */
    minimumBalance30Days?: number | null;
}

export const financialShieldService = {
    /**
     * Diagnóstico de salud financiera (`GET /api/v1/financial-shield/health`).
     */
    getHealth: async (): Promise<CashFlowHealth> => {
        const { data } = await api.get<CashFlowHealth>('/financial-shield/health');
        return data;
    },
};
