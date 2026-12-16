import { api } from '@/lib/api';

/** Liquidación propia del trabajador (solo de meses ya cerrados). */
export interface Payslip {
    id: number;
    period: string | null; // AAAA-MM
    baseSalary: number;
    taxableIncome: number;
    nonTaxableIncome: number;
    totalDiscounts: number;
    netSalary: number;
}

const MONTHS = [
    'Enero', 'Febrero', 'Marzo', 'Abril', 'Mayo', 'Junio',
    'Julio', 'Agosto', 'Septiembre', 'Octubre', 'Noviembre', 'Diciembre',
];

/** "2026-11" → "Noviembre 2026"; si no viene el período, la liquidación se nombra por su número. */
export function payslipTitle(payslip: Pick<Payslip, 'id' | 'period'>): string {
    const match = payslip.period?.match(/^(\d{4})-(\d{2})$/);
    if (!match) return `Liquidación N° ${payslip.id}`;
    const month = Number(match[2]);
    return month >= 1 && month <= 12 ? `${MONTHS[month - 1]} ${match[1]}` : `Liquidación N° ${payslip.id}`;
}

/** Ordena de la más reciente a la más antigua. */
export function sortPayslips(payslips: Payslip[]): Payslip[] {
    return [...payslips].sort((a, b) => (b.period ?? '').localeCompare(a.period ?? '') || b.id - a.id);
}

export const employeeService = {
    /** El backend responde 404 cuando el usuario no tiene una ficha de trabajador vinculada. */
    getMyPayslips: async (): Promise<Payslip[]> => {
        const { data } = await api.get<Payslip[]>('/payroll/me/payslips');
        return sortPayslips(data ?? []);
    },

    downloadMyPayslipPdf: async (payslip: Payslip): Promise<void> => {
        const { data } = await api.get(`/payroll/me/payslips/${payslip.id}/pdf`, { responseType: 'blob' });
        const url = window.URL.createObjectURL(data as Blob);
        const link = document.createElement('a');
        link.href = url;
        link.setAttribute('download', `liquidacion_${payslip.period ?? payslip.id}.pdf`);
        document.body.appendChild(link);
        link.click();
        link.remove();
        window.URL.revokeObjectURL(url);
    },
};
