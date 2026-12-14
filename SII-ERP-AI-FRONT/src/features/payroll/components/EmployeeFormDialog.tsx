'use client';

import { useEffect, useState, type FormEvent } from 'react';
import { Loader2 } from 'lucide-react';
import { toast } from 'sonner';
import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import {
    Dialog,
    DialogContent,
    DialogDescription,
    DialogFooter,
    DialogHeader,
    DialogTitle,
} from '@/components/ui/dialog';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { apiErrorMessage } from '@/lib/api-errors';
import { validateRut } from '@/lib/formatters';
import {
    useEmployeeDetail,
    usePayroll,
    type EmployeeDetail,
    type EmployeeInput,
} from '@/features/payroll/hooks/usePayroll';

/**
 * AFP que acepta el backend (EmployeeManagementService.normalizeAfp): son las que
 * tienen tasa vigente en los parámetros legales (V9).
 */
export const AFP_OPTIONS = ['Capital', 'Cuprum', 'Habitat', 'PlanVital', 'Provida', 'Modelo', 'Uno'] as const;

/** Tipos de contrato que acepta el backend (normalizeContract). */
export const CONTRACT_OPTIONS: { value: string; label: string }[] = [
    { value: 'INDEFINIDO', label: 'Indefinido' },
    { value: 'PLAZO_FIJO', label: 'Plazo fijo' },
    { value: 'CASA_PARTICULAR', label: 'Trabajador(a) de casa particular' },
];

const selectClass =
    'flex h-10 w-full rounded-md border border-input bg-background px-3 py-2 text-sm ring-offset-background focus:outline-none focus:ring-2 focus:ring-ring focus:ring-offset-2';

interface FormState {
    rut: string;
    fullName: string;
    baseSalary: string;
    afp: string;
    healthKind: 'FONASA' | 'ISAPRE';
    isapreName: string;
    isaprePlanUf: string;
    familyLoads: string;
    contractType: string;
    hireDate: string;
    weeklyHours: string;
    mealAllowance: string;
    transportAllowance: string;
}

const EMPTY: FormState = {
    rut: '',
    fullName: '',
    baseSalary: '',
    afp: '',
    healthKind: 'FONASA',
    isapreName: '',
    isaprePlanUf: '',
    familyLoads: '0',
    contractType: 'INDEFINIDO',
    hireDate: '',
    weeklyHours: '',
    mealAllowance: '',
    transportAllowance: '',
};

const str = (value: number | string | null | undefined) => (value == null ? '' : String(value));

function fromDetail(detail: EmployeeDetail): FormState {
    const isFonasa = (detail.healthSystem ?? '').toUpperCase().includes('FONASA');
    const afp = AFP_OPTIONS.find((option) => option.toUpperCase() === (detail.afp ?? '').toUpperCase()) ?? detail.afp ?? '';
    return {
        rut: detail.rut ?? '',
        fullName: detail.fullName ?? '',
        baseSalary: str(detail.baseSalary),
        afp,
        healthKind: isFonasa ? 'FONASA' : 'ISAPRE',
        isapreName: isFonasa ? '' : detail.healthSystem ?? '',
        isaprePlanUf: str(detail.isaprePlanUf),
        familyLoads: str(detail.familyLoads ?? 0),
        contractType: detail.contractType ?? 'INDEFINIDO',
        hireDate: detail.hireDate ?? '',
        weeklyHours: str(detail.weeklyHours),
        mealAllowance: str(detail.mealAllowance),
        transportAllowance: str(detail.transportAllowance),
    };
}

const optionalNumber = (value: string) => (value.trim() === '' ? null : Number(value));

type Errors = Partial<Record<keyof FormState, string>>;

function validate(form: FormState): Errors {
    const errors: Errors = {};
    if (!form.rut.trim()) errors.rut = 'El RUT es obligatorio.';
    else if (!validateRut(form.rut)) errors.rut = 'El RUT no es válido (revisa el dígito verificador).';
    if (!form.fullName.trim()) errors.fullName = 'El nombre es obligatorio.';
    const base = Number(form.baseSalary);
    if (!form.baseSalary.trim() || !Number.isFinite(base) || base <= 0) {
        errors.baseSalary = 'El sueldo base debe ser mayor que cero.';
    }
    if (!form.afp) errors.afp = 'Elige la AFP.';
    if (form.healthKind === 'ISAPRE') {
        if (!form.isapreName.trim()) errors.isapreName = 'Indica el nombre de la Isapre.';
        const plan = Number(form.isaprePlanUf);
        if (form.isaprePlanUf.trim() && (!Number.isFinite(plan) || plan < 0)) {
            errors.isaprePlanUf = 'El plan en UF no puede ser negativo.';
        }
    }
    const loads = Number(form.familyLoads);
    if (form.familyLoads.trim() && (!Number.isInteger(loads) || loads < 0 || loads > 30)) {
        errors.familyLoads = 'Las cargas deben ser un número entre 0 y 30.';
    }
    const hours = Number(form.weeklyHours);
    if (form.weeklyHours.trim() && (!Number.isInteger(hours) || hours < 1 || hours > 45)) {
        errors.weeklyHours = 'Las horas semanales van de 1 a 45.';
    }
    for (const key of ['mealAllowance', 'transportAllowance'] as const) {
        const value = Number(form[key]);
        if (form[key].trim() && (!Number.isFinite(value) || value < 0)) {
            errors[key] = 'No puede ser negativo.';
        }
    }
    return errors;
}

function toInput(form: FormState): EmployeeInput {
    return {
        rut: form.rut.trim(),
        fullName: form.fullName.trim(),
        baseSalary: Number(form.baseSalary),
        afp: form.afp,
        healthSystem: form.healthKind === 'FONASA' ? 'Fonasa' : form.isapreName.trim(),
        isaprePlanUf: form.healthKind === 'ISAPRE' ? optionalNumber(form.isaprePlanUf) : null,
        familyLoads: optionalNumber(form.familyLoads) ?? 0,
        contractType: form.contractType,
        hireDate: form.hireDate || null,
        weeklyHours: optionalNumber(form.weeklyHours),
        mealAllowance: optionalNumber(form.mealAllowance),
        transportAllowance: optionalNumber(form.transportAllowance),
    };
}

interface EmployeeFormDialogProps {
    /** `null`: alta. Un id: edición de ese empleado. */
    employeeId: number | null;
    open: boolean;
    onClose: () => void;
}

/** F39: alta y edición de empleados (ADMIN y HR; el backend responde 403 a otros roles). */
export function EmployeeFormDialog({ employeeId, open, onClose }: EmployeeFormDialogProps) {
    const editing = employeeId != null;
    const detail = useEmployeeDetail(open && editing ? employeeId : null);
    const { createEmployee, updateEmployee } = usePayroll();
    const [form, setForm] = useState<FormState>(EMPTY);
    const [errors, setErrors] = useState<Errors>({});
    const mutation = editing ? updateEmployee : createEmployee;

    useEffect(() => {
        if (!open) return;
        setErrors({});
        createEmployee.reset();
        updateEmployee.reset();
        setForm(editing && detail.data ? fromDetail(detail.data) : EMPTY);
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [open, employeeId, detail.data]);

    const set = <K extends keyof FormState>(key: K, value: FormState[K]) => {
        setForm((current) => ({ ...current, [key]: value }));
        setErrors((current) => ({ ...current, [key]: undefined }));
    };

    const submit = async (event: FormEvent) => {
        event.preventDefault();
        const found = validate(form);
        setErrors(found);
        if (Object.values(found).some(Boolean)) return;
        try {
            const input = toInput(form);
            if (editing) {
                await updateEmployee.mutateAsync({ id: employeeId, input });
                toast.success(`Empleado ${input.fullName} actualizado`);
            } else {
                await createEmployee.mutateAsync(input);
                toast.success(`Empleado ${input.fullName} registrado`);
            }
            onClose();
        } catch {
            // El error queda en mutation.error y se muestra en el formulario.
        }
    };

    const loadingDetail = editing && detail.isLoading;

    return (
        <Dialog open={open} onOpenChange={(value) => !value && onClose()}>
            <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-2xl">
                <DialogHeader>
                    <DialogTitle>{editing ? 'Editar empleado' : 'Nuevo empleado'}</DialogTitle>
                    <DialogDescription>
                        Datos que usa el cálculo de la liquidación: sueldo base, AFP, salud, contrato y
                        asignaciones no imponibles.
                    </DialogDescription>
                </DialogHeader>

                {detail.error ? (
                    <Alert variant="destructive" role="alert">
                        <AlertTitle>No se pudo cargar la ficha</AlertTitle>
                        <AlertDescription>{apiErrorMessage(detail.error)}</AlertDescription>
                    </Alert>
                ) : loadingDetail ? (
                    <p className="flex items-center gap-2 py-6 text-sm text-muted-foreground">
                        <Loader2 aria-hidden="true" className="h-4 w-4 animate-spin" /> Cargando ficha…
                    </p>
                ) : (
                    <form className="space-y-4" onSubmit={submit} noValidate aria-label="Ficha del empleado">
                        <div className="grid gap-4 sm:grid-cols-2">
                            <div className="space-y-2">
                                <Label htmlFor="emp-rut">RUT</Label>
                                <Input
                                    id="emp-rut"
                                    value={form.rut}
                                    onChange={(e) => set('rut', e.target.value)}
                                    placeholder="12.345.678-5"
                                    error={errors.rut}
                                    autoComplete="off"
                                />
                            </div>
                            <div className="space-y-2">
                                <Label htmlFor="emp-nombre">Nombre completo</Label>
                                <Input
                                    id="emp-nombre"
                                    value={form.fullName}
                                    onChange={(e) => set('fullName', e.target.value)}
                                    error={errors.fullName}
                                    autoComplete="off"
                                />
                            </div>
                            <div className="space-y-2">
                                <Label htmlFor="emp-sueldo">Sueldo base mensual (CLP)</Label>
                                <Input
                                    id="emp-sueldo"
                                    type="number"
                                    inputMode="numeric"
                                    min={1}
                                    step={1}
                                    value={form.baseSalary}
                                    onChange={(e) => set('baseSalary', e.target.value)}
                                    error={errors.baseSalary}
                                />
                            </div>
                            <div className="space-y-2">
                                <Label htmlFor="emp-contrato">Tipo de contrato</Label>
                                <select
                                    id="emp-contrato"
                                    className={selectClass}
                                    value={form.contractType}
                                    onChange={(e) => set('contractType', e.target.value)}
                                >
                                    {CONTRACT_OPTIONS.map((option) => (
                                        <option key={option.value} value={option.value}>
                                            {option.label}
                                        </option>
                                    ))}
                                </select>
                            </div>
                            <div className="space-y-2">
                                <Label htmlFor="emp-afp">AFP</Label>
                                <select
                                    id="emp-afp"
                                    className={selectClass}
                                    value={form.afp}
                                    onChange={(e) => set('afp', e.target.value)}
                                    aria-invalid={errors.afp ? true : undefined}
                                    aria-describedby={errors.afp ? 'emp-afp-error' : undefined}
                                >
                                    <option value="">Selecciona…</option>
                                    {AFP_OPTIONS.map((afp) => (
                                        <option key={afp} value={afp}>
                                            {afp}
                                        </option>
                                    ))}
                                </select>
                                {errors.afp && (
                                    <p id="emp-afp-error" role="alert" className="text-xs font-medium text-destructive">
                                        {errors.afp}
                                    </p>
                                )}
                            </div>
                            <div className="space-y-2">
                                <Label htmlFor="emp-salud">Sistema de salud</Label>
                                <select
                                    id="emp-salud"
                                    className={selectClass}
                                    value={form.healthKind}
                                    onChange={(e) => set('healthKind', e.target.value as FormState['healthKind'])}
                                >
                                    <option value="FONASA">Fonasa</option>
                                    <option value="ISAPRE">Isapre</option>
                                </select>
                            </div>
                            {form.healthKind === 'ISAPRE' && (
                                <>
                                    <div className="space-y-2">
                                        <Label htmlFor="emp-isapre">Isapre</Label>
                                        <Input
                                            id="emp-isapre"
                                            value={form.isapreName}
                                            onChange={(e) => set('isapreName', e.target.value)}
                                            error={errors.isapreName}
                                        />
                                    </div>
                                    <div className="space-y-2">
                                        <Label htmlFor="emp-plan">Plan pactado (UF)</Label>
                                        <Input
                                            id="emp-plan"
                                            type="number"
                                            min={0}
                                            step="0.01"
                                            value={form.isaprePlanUf}
                                            onChange={(e) => set('isaprePlanUf', e.target.value)}
                                            error={errors.isaprePlanUf}
                                            helpText="Se descuenta el mayor entre el 7 % y el plan."
                                        />
                                    </div>
                                </>
                            )}
                            <div className="space-y-2">
                                <Label htmlFor="emp-ingreso">Fecha de ingreso</Label>
                                <Input
                                    id="emp-ingreso"
                                    type="date"
                                    value={form.hireDate}
                                    onChange={(e) => set('hireDate', e.target.value)}
                                />
                            </div>
                            <div className="space-y-2">
                                <Label htmlFor="emp-cargas">Cargas familiares</Label>
                                <Input
                                    id="emp-cargas"
                                    type="number"
                                    min={0}
                                    max={30}
                                    step={1}
                                    value={form.familyLoads}
                                    onChange={(e) => set('familyLoads', e.target.value)}
                                    error={errors.familyLoads}
                                />
                            </div>
                            <div className="space-y-2">
                                <Label htmlFor="emp-horas">Horas semanales</Label>
                                <Input
                                    id="emp-horas"
                                    type="number"
                                    min={1}
                                    max={45}
                                    step={1}
                                    value={form.weeklyHours}
                                    onChange={(e) => set('weeklyHours', e.target.value)}
                                    error={errors.weeklyHours}
                                    helpText="Si se deja vacío se usa la jornada máxima legal."
                                />
                            </div>
                            <div className="space-y-2">
                                <Label htmlFor="emp-colacion">Colación (CLP)</Label>
                                <Input
                                    id="emp-colacion"
                                    type="number"
                                    min={0}
                                    step={1}
                                    value={form.mealAllowance}
                                    onChange={(e) => set('mealAllowance', e.target.value)}
                                    error={errors.mealAllowance}
                                />
                            </div>
                            <div className="space-y-2">
                                <Label htmlFor="emp-movilizacion">Movilización (CLP)</Label>
                                <Input
                                    id="emp-movilizacion"
                                    type="number"
                                    min={0}
                                    step={1}
                                    value={form.transportAllowance}
                                    onChange={(e) => set('transportAllowance', e.target.value)}
                                    error={errors.transportAllowance}
                                />
                            </div>
                        </div>

                        {mutation.error && (
                            <Alert variant="destructive" role="alert" data-testid="empleado-error">
                                <AlertTitle>No se guardó el empleado</AlertTitle>
                                <AlertDescription>{apiErrorMessage(mutation.error)}</AlertDescription>
                            </Alert>
                        )}

                        <DialogFooter>
                            <Button type="button" variant="outline" onClick={onClose}>
                                Cancelar
                            </Button>
                            <Button type="submit" disabled={mutation.isPending}>
                                {mutation.isPending && (
                                    <Loader2 aria-hidden="true" className="mr-2 h-4 w-4 animate-spin" />
                                )}
                                {editing ? 'Guardar cambios' : 'Registrar empleado'}
                            </Button>
                        </DialogFooter>
                    </form>
                )}
            </DialogContent>
        </Dialog>
    );
}
