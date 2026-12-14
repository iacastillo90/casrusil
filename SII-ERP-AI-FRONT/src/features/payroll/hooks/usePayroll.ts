import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import api from '@/lib/axios';

/** Empleado expuesto por `GET /payroll/employees` (EmployeeResponse). */
export interface Employee {
    id: number;
    name: string;
    rut: string;
    base: number;
    afp: string;
    isapre: string;
}

/** Liquidación devuelta por `POST /payroll/calculate` (PayslipResponse). */
export interface Payslip {
    id: number;
    employeeName: string;
    rut: string;
    period: string;
    taxableIncome: number;
    nonTaxableIncome: number;
    totalDiscounts: number;
    netSalary: number;
}

export interface PayrollPeriod {
    year: number;
    month: number;
}

export interface PayrollPeriodRecord {
    id: number;
    period: string;
    ufValue: number;
    utmValue: number;
    closed: boolean;
}

export const usePayroll = () => {
    const queryClient = useQueryClient();

    const employeesQuery = useQuery({
        queryKey: ['payroll', 'employees'],
        queryFn: async () => {
            const { data } = await api.get<Employee[]>('/payroll/employees');
            return data ?? [];
        },
    });

    /**
     * Crea o abre el período de remuneraciones (idempotente).
     * 409 si está cerrado; 400 si no hay UF/UTM para el año.
     */
    const openPeriod = useMutation({
        mutationFn: async (period: PayrollPeriod) => {
            const { data } = await api.post<PayrollPeriodRecord>('/payroll/periods', period);
            return data;
        },
    });

    /** Calcula la nómina del período: crea/actualiza las liquidaciones. */
    const calculatePayroll = useMutation({
        mutationFn: async (period: PayrollPeriod) => {
            const { data } = await api.post<Payslip[]>('/payroll/calculate', period);
            return data ?? [];
        },
        onSuccess: () => queryClient.invalidateQueries({ queryKey: ['payroll'] }),
    });

    /** Descarga el archivo Previred del período como texto plano. */
    const exportPrevired = useMutation({
        mutationFn: async (period: PayrollPeriod) => {
            const response = await api.post('/payroll/previred/export', period, {
                responseType: 'blob',
            });
            const blob = new Blob([response.data], { type: 'text/plain;charset=utf-8' });
            const url = URL.createObjectURL(blob);
            const link = document.createElement('a');
            link.href = url;
            link.download = `previred_${period.year}_${String(period.month).padStart(2, '0')}.txt`;
            document.body.appendChild(link);
            link.click();
            link.remove();
            URL.revokeObjectURL(url);
        },
    });

    return {
        employees: employeesQuery.data ?? [],
        isLoading: employeesQuery.isLoading,
        isFetching: employeesQuery.isFetching,
        error: employeesQuery.error,
        refetch: employeesQuery.refetch,
        openPeriod,
        calculatePayroll,
        exportPrevired,
    };
};

/**
 * F36: la última nómina calculada de cada período queda guardada en la sesión
 * del navegador, para mostrarla al volver a /payroll. El backend no tiene
 * todavía un GET de liquidaciones por período (pendiente: ver informe H2); si
 * lo tuviera, esto se reemplaza por esa consulta.
 */
const payrollKey = (companyId: string | null | undefined, suffix: string) =>
    `sii-erp:payroll:${companyId ?? 'sin-empresa'}:${suffix}`;

export interface StoredPayroll {
    period: string;
    calculatedAt: string;
    payslips: Payslip[];
}

const storage = (): Storage | null => {
    try {
        return typeof window === 'undefined' ? null : window.sessionStorage;
    } catch {
        return null;
    }
};

export function loadStoredPayroll(companyId: string | null | undefined, period: string): StoredPayroll | null {
    const raw = storage()?.getItem(payrollKey(companyId, period));
    if (!raw) return null;
    try {
        const parsed = JSON.parse(raw) as StoredPayroll;
        return Array.isArray(parsed?.payslips) ? parsed : null;
    } catch {
        return null;
    }
}

export function saveStoredPayroll(companyId: string | null | undefined, period: string, payslips: Payslip[]): StoredPayroll {
    const record: StoredPayroll = { period, calculatedAt: new Date().toISOString(), payslips };
    storage()?.setItem(payrollKey(companyId, period), JSON.stringify(record));
    storage()?.setItem(payrollKey(companyId, 'ultimo-periodo'), period);
    return record;
}

export function loadLastPayrollPeriod(companyId: string | null | undefined): string | null {
    return storage()?.getItem(payrollKey(companyId, 'ultimo-periodo')) ?? null;
}
