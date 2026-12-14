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

/** Ficha completa del empleado (`GET/POST/PUT /payroll/employees/{id}`, EmployeeDetailResponse). */
export interface EmployeeDetail {
    id: number;
    rut: string;
    fullName: string;
    baseSalary: number;
    afp: string;
    healthSystem: string;
    isaprePlanUf: number | null;
    familyLoads: number | null;
    contractType: string | null;
    hireDate: string | null;
    gender: string | null;
    weeklyHours: number | null;
    mealAllowance: number | null;
    transportAllowance: number | null;
}

/** Cuerpo de alta y edición (EmployeeRequest). Sin `userId`: el vínculo con un usuario va aparte. */
export interface EmployeeInput {
    rut: string;
    fullName: string;
    baseSalary: number;
    afp: string;
    healthSystem: string;
    isaprePlanUf?: number | null;
    familyLoads?: number | null;
    contractType?: string | null;
    hireDate?: string | null;
    gender?: string | null;
    weeklyHours?: number | null;
    mealAllowance?: number | null;
    transportAllowance?: number | null;
}

/** Liquidación devuelta por `POST /payroll/calculate` y `GET /payroll/payslips` (PayslipResponse). */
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

    /** Alta de empleado (ADMIN y HR). */
    const createEmployee = useMutation({
        mutationFn: async (input: EmployeeInput) => {
            const { data } = await api.post<EmployeeDetail>('/payroll/employees', input);
            return data;
        },
        onSuccess: () => queryClient.invalidateQueries({ queryKey: ['payroll', 'employees'] }),
    });

    /** Edición de empleado (ADMIN y HR). */
    const updateEmployee = useMutation({
        mutationFn: async ({ id, input }: { id: number; input: EmployeeInput }) => {
            const { data } = await api.put<EmployeeDetail>(`/payroll/employees/${id}`, input);
            return data;
        },
        onSuccess: (_data, { id }) => {
            void queryClient.invalidateQueries({ queryKey: ['payroll', 'employees'] });
            void queryClient.invalidateQueries({ queryKey: ['payroll', 'employee', id] });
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
        createEmployee,
        updateEmployee,
    };
};

/** Ficha completa de un empleado para editarla (null = no se carga). */
export const useEmployeeDetail = (id: number | null) =>
    useQuery({
        queryKey: ['payroll', 'employee', id],
        enabled: id != null,
        staleTime: 0,
        queryFn: async () => {
            const { data } = await api.get<EmployeeDetail>(`/payroll/employees/${id}`);
            return data;
        },
    });

/**
 * F36: liquidaciones ya calculadas del período (`GET /payroll/payslips`), la
 * última de cada empleado. Lista vacía si el período no existe o no se calculó.
 */
export const usePayslips = (year: number, month: number) =>
    useQuery({
        queryKey: ['payroll', 'payslips', year, month],
        enabled: Number.isInteger(year) && Number.isInteger(month) && month >= 1 && month <= 12,
        queryFn: async () => {
            const { data } = await api.get<Payslip[]>('/payroll/payslips', { params: { year, month } });
            return data ?? [];
        },
    });

/**
 * Último período trabajado en /payroll, guardado en la sesión del navegador para
 * volver a él. Las liquidaciones se leen del backend (`usePayslips`).
 */
const payrollKey = (companyId: string | null | undefined, suffix: string) =>
    `sii-erp:payroll:${companyId ?? 'sin-empresa'}:${suffix}`;

const storage = (): Storage | null => {
    try {
        return typeof window === 'undefined' ? null : window.sessionStorage;
    } catch {
        return null;
    }
};

export function saveLastPayrollPeriod(companyId: string | null | undefined, period: string): void {
    storage()?.setItem(payrollKey(companyId, 'ultimo-periodo'), period);
}

export function loadLastPayrollPeriod(companyId: string | null | undefined): string | null {
    return storage()?.getItem(payrollKey(companyId, 'ultimo-periodo')) ?? null;
}
