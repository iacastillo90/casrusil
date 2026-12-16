import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import api from '@/lib/axios';

export interface Employee {
    id: number;
    rut: string;
    fullName: string;
    baseSalary: number;
    afp: string;
    healthSystem: string;
    healthPlanUf: number | null;
    familyLoads: number;
    contractType: 'INDEFINIDO' | 'PLAZO_FIJO';
    nonTaxableAllowance: number | null;
    active: boolean;
    /** false si la AFP no está en la tabla de tasas vigentes (se usaría la tasa por defecto). */
    afpRecognized: boolean;
    /** Usuario vinculado para que vea sus propias liquidaciones; null si no tiene. */
    userId: string | null;
}

/** Usuario de la empresa que se puede vincular a una ficha. */
export interface LinkableUser {
    id: string;
    fullName: string | null;
    email: string;
    role: string | null;
}

export interface EmployeeInput {
    rut: string;
    fullName: string;
    baseSalary: number;
    afp: string;
    healthSystem: string;
    healthPlanUf?: number | null;
    familyLoads?: number;
    contractType: string;
    nonTaxableAllowance?: number | null;
}

export interface PayrollPeriod {
    id: number;
    period: string; // AAAA-MM
    ufValue: number;
    utmValue: number;
    minimumWage: number;
    closed: boolean;
}

export interface Payslip {
    id: number;
    employeeId: number;
    employeeName: string | null;
    rut: string | null;
    period: string | null;
    baseSalary: number;
    gratification: number;
    taxableIncome: number;
    nonTaxableIncome: number;
    afpDiscount: number;
    healthDiscount: number;
    unemploymentInsurance: number;
    singleTax: number;
    totalDiscounts: number;
    netSalary: number;
    employerContributions: number;
    employerCost: number;
}

export interface YearMonth {
    year: number;
    month: number;
}

const toPeriodKey = (ym: YearMonth) => `${ym.year}-${String(ym.month).padStart(2, '0')}`;

function download(blob: Blob, filename: string) {
    const url = window.URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.setAttribute('download', filename);
    document.body.appendChild(link);
    link.click();
    link.remove();
    window.URL.revokeObjectURL(url);
}

export const usePayroll = (ym: YearMonth) => {
    const queryClient = useQueryClient();
    const periodKey = toPeriodKey(ym);

    const employeesQuery = useQuery({
        queryKey: ['payroll', 'employees'],
        queryFn: async () => (await api.get<Employee[]>('/payroll/employees')).data,
    });

    const periodsQuery = useQuery({
        queryKey: ['payroll', 'periods'],
        queryFn: async () => (await api.get<PayrollPeriod[]>('/payroll/periods')).data,
    });

    const period = periodsQuery.data?.find((p) => p.period === periodKey) ?? null;

    const payslipsQuery = useQuery({
        queryKey: ['payroll', 'payslips', periodKey],
        enabled: !!period,
        queryFn: async () =>
            (await api.get<Payslip[]>('/payroll/payslips', { params: { year: ym.year, month: ym.month } })).data,
    });

    const invalidate = () => queryClient.invalidateQueries({ queryKey: ['payroll'] });

    const saveEmployee = useMutation({
        mutationFn: async ({ id, input }: { id?: number; input: EmployeeInput }) =>
            id
                ? (await api.put<Employee>(`/payroll/employees/${id}`, input)).data
                : (await api.post<Employee>('/payroll/employees', input)).data,
        onSuccess: invalidate,
    });

    const linkableUsersQuery = useQuery({
        queryKey: ['payroll', 'linkable-users'],
        queryFn: async () => (await api.get<LinkableUser[]>('/payroll/linkable-users')).data,
    });

    const linkUser = useMutation({
        mutationFn: async ({ employeeId, userId }: { employeeId: number; userId: string | null }) =>
            (await api.put<Employee>(`/payroll/employees/${employeeId}/user`, { userId })).data,
        onSuccess: invalidate,
    });

    const deactivateEmployee = useMutation({
        mutationFn: async (id: number) => (await api.post<Employee>(`/payroll/employees/${id}/deactivate`)).data,
        onSuccess: invalidate,
    });

    const openPeriod = useMutation({
        mutationFn: async (input: { ufValue: number; utmValue: number; minimumWage: number }) =>
            (await api.post<PayrollPeriod>('/payroll/periods', { ...ym, ...input })).data,
        onSuccess: invalidate,
    });

    const calculate = useMutation({
        mutationFn: async () => (await api.post<Payslip[]>('/payroll/calculate', ym)).data,
        onSuccess: invalidate,
    });

    const closePeriod = useMutation({
        mutationFn: async () => (await api.post<PayrollPeriod>('/payroll/periods/close', ym)).data,
        onSuccess: invalidate,
    });

    const downloadPrevired = useMutation({
        mutationFn: async () => {
            const { data } = await api.post('/payroll/previred/export', ym, { responseType: 'blob' });
            download(data as Blob, `previred_${ym.year}_${String(ym.month).padStart(2, '0')}.txt`);
        },
    });

    const downloadPayslipPdf = useMutation({
        mutationFn: async (payslipId: number) => {
            const { data } = await api.get(`/payroll/payslip/${payslipId}/pdf`, { responseType: 'blob' });
            download(data as Blob, `liquidacion_${payslipId}.pdf`);
        },
    });

    return {
        employees: employeesQuery.data ?? [],
        period,
        payslips: period ? payslipsQuery.data ?? [] : [],
        isLoading: employeesQuery.isLoading || periodsQuery.isLoading,
        error: employeesQuery.error ?? periodsQuery.error,
        linkableUsers: linkableUsersQuery.data ?? [],
        saveEmployee,
        linkUser,
        deactivateEmployee,
        openPeriod,
        calculate,
        closePeriod,
        downloadPrevired,
        downloadPayslipPdf,
    };
};

/** El cliente HTTP ya convierte los 400/409 del backend en un Error con el motivo en español. */
export function payrollErrorMessage(error: unknown, fallback: string): string {
    return error instanceof Error && error.message ? error.message : fallback;
}
