import api from '@/lib/axios';

export type AnomalySeverity = 'INFO' | 'WARNING' | 'CRITICAL';

export interface AnomalyWarning {
    code: string;
    message: string;
    severity: AnomalySeverity;
}

/** Totales de un lado del cruce (SiiAuditReportDTO.TaxSummary). */
export interface SiiTaxSummary {
    netAmount: number;
    iva: number;
    documentCount: number;
}

/** DTO real de la comparación con el SII (SiiAuditReportDTO). */
export interface SiiAuditStatus {
    siiTotal: SiiTaxSummary | null;
    erpTotal: SiiTaxSummary | null;
    discrepancies: { type: string; folio: number | null }[] | null;
    isMatch?: boolean;
    match?: boolean;
}

export interface F29Preview {
    period: string;
    vatDebit: number;
    vatCredit: number;
    vatPayable: number;
    vatRecoverable: number;
    feeWithholding: number;
    totalPayable: number;
}

export interface TaxParameters {
    id: string;
    utmValue: number;
    ufValue: number;
    bheRetentionRate: number;
}

export interface ComplianceDashboard {
    /** null cuando la comparación con el SII no está disponible (p. ej. sin token). */
    siiStatus: SiiAuditStatus | null;
    f29Preview: F29Preview;
    aiAlerts: AnomalyWarning[];
    acuseReciboAlerts: AnomalyWarning[];
    taxParameters: TaxParameters | null;
    globalHealthScore: number;
    /** Secciones no disponibles, explicadas en español por el backend. */
    warnings?: string[];
}

export const complianceService = {
    /**
     * Dashboard tributario unificado (`GET /api/v1/compliance/dashboard`).
     * La empresa se resuelve desde el JWT en el backend.
     */
    getDashboard: async (period?: string): Promise<ComplianceDashboard> => {
        // Sin header de empresa: el backend la toma del JWT (CompanyContext).
        const { data } = await api.get<ComplianceDashboard>('/compliance/dashboard', {
            params: period ? { period } : undefined,
        });
        return data;
    },
};
