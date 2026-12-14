import { api } from '@/lib/api';

export interface MonthlyComparison {
    month: string;
    total: number;
    sustainable: number;
}

export interface GreenProvider {
    id: string;
    name: string;
    ecoScore: number;
    totalPurchased: number;
    category?: string;
}

export interface GreenPassport {
    // Métricas de salud (compatibilidad con consumidores previos)
    financialHealth?: number;
    environmentalHealth?: number;
    carbonFootprint?: number;
    greenSuppliers?: number;
    riskLevel?: string;

    // Métricas del dashboard de sostenibilidad
    scoreLevel: string;
    ecoScore: number;
    /**
     * false cuando no hay ningún dato ambiental (sin proveedores verdes ni
     * huella de carbono): el backend igual envía 50 por su base fija, y la UI
     * no debe mostrarlo como un puntaje real.
     */
    hasEcoData: boolean;
    certifications: string[];
    lastUpdated: string;
    totalPurchases: number;
    sustainablePurchases: number;
    sustainablePercentage: number;
    monthlyComparison: MonthlyComparison[];
    topGreenProviders: GreenProvider[];
}

export interface EsgReport {
    scope1Emissions: number;
    scope2Emissions: number;
    scope3Emissions: number;
    totalEmissions: number;
    aiRecommendations: string[];
}

/**
 * D11 / B18: sin los parámetros oficiales del programa CORFO el backend responde
 * `dataAvailable: false` y los montos en `null`; no se estima ningún beneficio.
 */
export interface CorfoSimulation {
    eligibilityStatus: string;
    taxRebatePercentage: number | null;
    preferentialCreditRate: number | null;
    nextLevelRequirement: string | null;
    dataAvailable: boolean;
    message: string | null;
}

export interface InvoiceSustainability {
    ecoScore: number;
    carbonFootprint: number;
    isGreenProvider: boolean;
    recommendations: string[];
}

const emptyGreenPassport: GreenPassport = {
    scoreLevel: 'Sin datos',
    ecoScore: 0,
    hasEcoData: false,
    certifications: [],
    lastUpdated: new Date().toISOString(),
    totalPurchases: 0,
    sustainablePurchases: 0,
    sustainablePercentage: 0,
    monthlyComparison: [],
    topGreenProviders: [],
};

export const sustainabilityService = {
    getGreenPassport: async (): Promise<GreenPassport> => {
        // Sin try/catch: un error no debe pintarse como "Eco-Score 0"; la
        // página muestra "Datos no disponibles".
        const response = await api.get<Partial<GreenPassport>>('/sustainability/score');
        const data = response.data ?? {};
        // Se combinan los valores del backend con los valores por defecto para
        // garantizar que todos los campos requeridos estén presentes en la UI.
        // El backend (GreenPassportDTO) envía el puntaje como
        // `environmentalHealth` (0-100), no como `ecoScore`: antes el
        // gauge mostraba 0 aunque el backend enviara 50 (F12).
        return {
            ...emptyGreenPassport,
            ...data,
            ecoScore: Number(data.ecoScore ?? data.environmentalHealth ?? 0),
            // calculateEnvironmentalHealth parte de una base fija de 50: sin
            // proveedores verdes ni huella registrada, ese 50 no mide nada.
            hasEcoData: Number(data.greenSuppliers ?? 0) > 0 || Number(data.carbonFootprint ?? 0) > 0,
        };
    },
    getEsgReport: async (): Promise<EsgReport> => {
        const response = await api.get<EsgReport>('/sustainability/esg-report');
        return response.data;
    },
    getCorfoSimulation: async (): Promise<CorfoSimulation> => {
        const response = await api.get<CorfoSimulation>('/sustainability/corfo-simulator');
        return response.data;
    },
};
