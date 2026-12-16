"use client";

import { useState } from "react";
import { Users, FileText, Download, Calculator, Lock, UserPlus, AlertTriangle, Link2 } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
    Dialog,
    DialogContent,
    DialogFooter,
    DialogHeader,
    DialogTitle,
} from "@/components/ui/dialog";
import { formatCLP, validateRut } from "@/lib/formatters";
import { toast } from "sonner";

import {
    usePayroll,
    payrollErrorMessage,
    type Employee,
    type EmployeeInput,
} from "@/features/payroll/hooks/usePayroll";

const MONTHS = [
    "Enero", "Febrero", "Marzo", "Abril", "Mayo", "Junio",
    "Julio", "Agosto", "Septiembre", "Octubre", "Noviembre", "Diciembre",
];
const AFPS = ["Capital", "Cuprum", "Habitat", "PlanVital", "ProVida", "Modelo", "Uno"];

const emptyEmployee: EmployeeInput = {
    rut: "",
    fullName: "",
    baseSalary: 0,
    afp: "Habitat",
    healthSystem: "FONASA",
    healthPlanUf: null,
    familyLoads: 0,
    contractType: "INDEFINIDO",
    nonTaxableAllowance: null,
};

export default function PayrollPage() {
    const today = new Date();
    const [ym, setYm] = useState({ year: today.getFullYear(), month: today.getMonth() + 1 });
    const payroll = usePayroll(ym);
    const { employees, period, payslips } = payroll;

    const [indicators, setIndicators] = useState({ ufValue: "", utmValue: "", minimumWage: "" });
    const [editing, setEditing] = useState<{ id?: number; input: EmployeeInput } | null>(null);
    const [linking, setLinking] = useState<{ employee: Employee; userId: string } | null>(null);
    const userLabel = (userId: string | null) => {
        if (!userId) return null;
        const user = payroll.linkableUsers.find((u) => u.id === userId);
        return user ? user.fullName || user.email : "Usuario vinculado";
    };

    const run = async (action: () => Promise<unknown>, ok: string, fail: string) => {
        try {
            await action();
            toast.success(ok);
        } catch (error) {
            toast.error(payrollErrorMessage(error, fail));
        }
    };

    const totals = payslips.reduce(
        (acc, p) => ({
            net: acc.net + (p.netSalary ?? 0),
            employer: acc.employer + (p.employerContributions ?? 0),
            cost: acc.cost + (p.employerCost ?? 0),
        }),
        { net: 0, employer: 0, cost: 0 },
    );
    const activeEmployees = employees.filter((e) => e.active);
    const periodLabel = `${MONTHS[ym.month - 1]} ${ym.year}`;

    const handleOpenPeriod = () => {
        const ufValue = Number(indicators.ufValue.replace(",", "."));
        const utmValue = Number(indicators.utmValue);
        const minimumWage = Number(indicators.minimumWage);
        if (!(ufValue > 0 && utmValue > 0 && minimumWage > 0)) {
            toast.error("Ingresa la UF, la UTM y el ingreso mínimo del mes.");
            return;
        }
        run(() => payroll.openPeriod.mutateAsync({ ufValue, utmValue, minimumWage }),
            `Período ${periodLabel} abierto`, "No se pudo abrir el período");
    };

    const handleSaveEmployee = () => {
        if (!editing) return;
        const { input, id } = editing;
        if (!validateRut(input.rut)) {
            toast.error("El RUT no es válido.");
            return;
        }
        if (!input.fullName.trim() || !(input.baseSalary > 0)) {
            toast.error("Completa el nombre y el sueldo base.");
            return;
        }
        run(async () => {
            await payroll.saveEmployee.mutateAsync({ id, input });
            setEditing(null);
        }, id ? "Trabajador actualizado" : "Trabajador agregado", "No se pudo guardar el trabajador");
    };

    const editEmployee = (e: Employee) =>
        setEditing({
            id: e.id,
            input: {
                rut: e.rut,
                fullName: e.fullName,
                baseSalary: e.baseSalary,
                afp: e.afp,
                healthSystem: e.healthSystem,
                healthPlanUf: e.healthPlanUf,
                familyLoads: e.familyLoads,
                contractType: e.contractType,
                nonTaxableAllowance: e.nonTaxableAllowance,
            },
        });

    if (payroll.isLoading) {
        return <div className="p-6 text-center text-slate-500">Cargando remuneraciones...</div>;
    }

    return (
        <div className="space-y-6 p-6 animate-in fade-in duration-500">
            <div className="flex flex-wrap justify-between items-center gap-4">
                <div>
                    <h1 className="text-3xl font-bold tracking-tight flex items-center gap-2">
                        <Users className="h-8 w-8 text-indigo-600" />
                        Remuneraciones
                    </h1>
                    <p className="text-muted-foreground mt-1">
                        Liquidaciones según el Código del Trabajo, archivo Previred y centralización contable.
                    </p>
                </div>
                <div className="flex items-center gap-2">
                    <select
                        aria-label="Mes"
                        className="h-10 rounded-md border border-input bg-background px-3 text-sm"
                        value={ym.month}
                        onChange={(e) => setYm({ ...ym, month: Number(e.target.value) })}
                    >
                        {MONTHS.map((m, i) => (
                            <option key={m} value={i + 1}>{m}</option>
                        ))}
                    </select>
                    <Input
                        aria-label="Año"
                        type="number"
                        className="w-24"
                        value={ym.year}
                        onChange={(e) => setYm({ ...ym, year: Number(e.target.value) || ym.year })}
                    />
                </div>
            </div>

            {/* Período */}
            <Card className="shadow-sm">
                <CardHeader className="pb-3">
                    <CardTitle className="text-lg flex items-center justify-between">
                        Período {periodLabel}
                        {period ? (
                            <Badge variant={period.closed ? "secondary" : "outline"}>
                                {period.closed ? "Cerrado y contabilizado" : "Abierto"}
                            </Badge>
                        ) : (
                            <Badge variant="outline">Sin abrir</Badge>
                        )}
                    </CardTitle>
                </CardHeader>
                <CardContent className="space-y-4">
                    {!period || !period.closed ? (
                        <div className="grid grid-cols-1 md:grid-cols-4 gap-3 items-end">
                            <div>
                                <Label htmlFor="uf">UF del último día del mes anterior</Label>
                                <Input id="uf" inputMode="decimal" placeholder={period ? String(period.ufValue) : "41439,89"}
                                    value={indicators.ufValue}
                                    onChange={(e) => setIndicators({ ...indicators, ufValue: e.target.value })} />
                            </div>
                            <div>
                                <Label htmlFor="utm">UTM del mes</Label>
                                <Input id="utm" inputMode="numeric" placeholder={period ? String(period.utmValue) : "72802"}
                                    value={indicators.utmValue}
                                    onChange={(e) => setIndicators({ ...indicators, utmValue: e.target.value })} />
                            </div>
                            <div>
                                <Label htmlFor="imm">Ingreso mínimo mensual</Label>
                                <Input id="imm" inputMode="numeric" placeholder={period ? String(period.minimumWage) : "553553"}
                                    value={indicators.minimumWage}
                                    onChange={(e) => setIndicators({ ...indicators, minimumWage: e.target.value })} />
                            </div>
                            <Button variant="outline" onClick={handleOpenPeriod} disabled={payroll.openPeriod.isPending}>
                                {period ? "Actualizar indicadores" : "Abrir período"}
                            </Button>
                        </div>
                    ) : (
                        <p className="text-sm text-slate-600">
                            UF {period.ufValue} · UTM {formatCLP(period.utmValue)} · Ingreso mínimo {formatCLP(period.minimumWage)}
                        </p>
                    )}

                    <div className="flex flex-wrap gap-3">
                        <Button className="gap-2" disabled={!period || period.closed || payroll.calculate.isPending}
                            onClick={() => run(() => payroll.calculate.mutateAsync(), "Liquidaciones calculadas",
                                "No se pudo calcular la nómina")}>
                            <Calculator className="w-4 h-4" />
                            {payroll.calculate.isPending ? "Calculando..." : "Calcular liquidaciones"}
                        </Button>
                        <Button variant="outline" className="gap-2" disabled={payslips.length === 0 || payroll.downloadPrevired.isPending}
                            onClick={() => run(() => payroll.downloadPrevired.mutateAsync(), "Archivo Previred descargado",
                                "No se pudo generar el archivo Previred")}>
                            <Download className="w-4 h-4" /> Descargar archivo Previred
                        </Button>
                        <Button variant="outline" className="gap-2" disabled={!period || period.closed || payslips.length === 0 || payroll.closePeriod.isPending}
                            onClick={() => {
                                if (window.confirm(`¿Cerrar ${periodLabel}? Se registrará el asiento de remuneraciones y no se podrá recalcular.`)) {
                                    run(() => payroll.closePeriod.mutateAsync(), "Período cerrado y contabilizado",
                                        "No se pudo cerrar el período");
                                }
                            }}>
                            <Lock className="w-4 h-4" /> Cerrar y contabilizar
                        </Button>
                    </div>
                    <p className="text-xs text-slate-500">
                        El archivo Previred se descarga para cargarlo en previred.com; valídalo con el Editor de Previred antes de pagar.
                    </p>
                </CardContent>
            </Card>

            {/* KPIs */}
            <div className="grid grid-cols-1 md:grid-cols-4 gap-4">
                <Kpi label="Dotación activa" value={String(activeEmployees.length)} />
                <Kpi label="Líquido a pagar" value={formatCLP(totals.net)} />
                <Kpi label="Aportes del empleador" value={formatCLP(totals.employer)} hint="SIS, reforma previsional, cesantía y mutual" />
                <Kpi label="Costo empresa" value={formatCLP(totals.cost)} />
            </div>

            {/* Liquidaciones */}
            <Card className="shadow-sm">
                <CardHeader className="pb-3">
                    <CardTitle className="text-lg">Liquidaciones de {periodLabel}</CardTitle>
                </CardHeader>
                <div className="overflow-x-auto">
                    <table className="w-full text-sm text-left">
                        <thead className="text-xs text-slate-500 uppercase border-b">
                            <tr>
                                <th className="px-4 py-3">Trabajador</th>
                                <th className="px-4 py-3 text-right">Imponible</th>
                                <th className="px-4 py-3 text-right">AFP</th>
                                <th className="px-4 py-3 text-right">Salud</th>
                                <th className="px-4 py-3 text-right">Cesantía</th>
                                <th className="px-4 py-3 text-right">Imp. único</th>
                                <th className="px-4 py-3 text-right">Líquido</th>
                                <th className="px-4 py-3" />
                            </tr>
                        </thead>
                        <tbody className="divide-y">
                            {payslips.length === 0 ? (
                                <tr>
                                    <td colSpan={8} className="px-4 py-6 text-center text-slate-500">
                                        {period ? "Aún no se calculan las liquidaciones del período." : "Abre el período para calcular la nómina."}
                                    </td>
                                </tr>
                            ) : (
                                payslips.map((p) => (
                                    <tr key={p.id}>
                                        <td className="px-4 py-3">
                                            <div className="font-medium">{p.employeeName ?? `Trabajador ${p.employeeId}`}</div>
                                            <div className="text-xs text-slate-500 font-mono">{p.rut}</div>
                                        </td>
                                        <td className="px-4 py-3 text-right">{formatCLP(p.taxableIncome)}</td>
                                        <td className="px-4 py-3 text-right">{formatCLP(p.afpDiscount)}</td>
                                        <td className="px-4 py-3 text-right">{formatCLP(p.healthDiscount)}</td>
                                        <td className="px-4 py-3 text-right">{formatCLP(p.unemploymentInsurance)}</td>
                                        <td className="px-4 py-3 text-right">{formatCLP(p.singleTax)}</td>
                                        <td className="px-4 py-3 text-right font-semibold">{formatCLP(p.netSalary)}</td>
                                        <td className="px-4 py-3 text-right">
                                            <Button variant="ghost" size="sm" className="gap-1"
                                                onClick={() => run(() => payroll.downloadPayslipPdf.mutateAsync(p.id),
                                                    "Liquidación descargada", "No se pudo descargar la liquidación")}>
                                                <FileText className="w-4 h-4" /> PDF
                                            </Button>
                                        </td>
                                    </tr>
                                ))
                            )}
                        </tbody>
                    </table>
                </div>
            </Card>

            {/* Trabajadores */}
            <Card className="shadow-sm">
                <CardHeader className="pb-3">
                    <CardTitle className="text-lg flex items-center justify-between">
                        Trabajadores
                        <Button size="sm" className="gap-2" onClick={() => setEditing({ input: { ...emptyEmployee } })}>
                            <UserPlus className="w-4 h-4" /> Agregar trabajador
                        </Button>
                    </CardTitle>
                </CardHeader>
                <div className="overflow-x-auto">
                    <table className="w-full text-sm text-left">
                        <thead className="text-xs text-slate-500 uppercase border-b">
                            <tr>
                                <th className="px-4 py-3">Nombre</th>
                                <th className="px-4 py-3">RUT</th>
                                <th className="px-4 py-3">Previsión</th>
                                <th className="px-4 py-3">Contrato</th>
                                <th className="px-4 py-3">Acceso a sus liquidaciones</th>
                                <th className="px-4 py-3 text-right">Sueldo base</th>
                                <th className="px-4 py-3" />
                            </tr>
                        </thead>
                        <tbody className="divide-y">
                            {employees.map((e) => (
                                <tr key={e.id} className={e.active ? "" : "opacity-50"}>
                                    <td className="px-4 py-3 font-medium">{e.fullName}</td>
                                    <td className="px-4 py-3 font-mono text-xs">{e.rut}</td>
                                    <td className="px-4 py-3">
                                        <div className="flex gap-2 items-center">
                                            <Badge variant="outline">{e.afp}</Badge>
                                            <Badge variant="outline">{e.healthSystem}</Badge>
                                            {!e.afpRecognized && (
                                                <span title="AFP sin tasa configurada: se usa la tasa por defecto">
                                                    <AlertTriangle className="w-4 h-4 text-amber-500" />
                                                </span>
                                            )}
                                        </div>
                                    </td>
                                    <td className="px-4 py-3">{e.contractType === "PLAZO_FIJO" ? "Plazo fijo" : "Indefinido"}</td>
                                    <td className="px-4 py-3">
                                        {e.userId ? (
                                            <span className="text-sm">{userLabel(e.userId)}</span>
                                        ) : (
                                            <span className="text-xs text-slate-400">Sin usuario</span>
                                        )}
                                    </td>
                                    <td className="px-4 py-3 text-right">{formatCLP(e.baseSalary)}</td>
                                    <td className="px-4 py-3 text-right space-x-1">
                                        {e.active && (
                                            <>
                                                <Button variant="ghost" size="sm" onClick={() => editEmployee(e)}>Editar</Button>
                                                <Button variant="ghost" size="sm" className="gap-1"
                                                    onClick={() => setLinking({ employee: e, userId: e.userId ?? "" })}>
                                                    <Link2 className="w-3 h-3" /> Usuario
                                                </Button>
                                                <Button variant="ghost" size="sm"
                                                    onClick={() => {
                                                        if (window.confirm(`¿Desactivar a ${e.fullName}? No se incluirá en las próximas nóminas.`)) {
                                                            run(() => payroll.deactivateEmployee.mutateAsync(e.id),
                                                                "Trabajador desactivado", "No se pudo desactivar");
                                                        }
                                                    }}>
                                                    Desactivar
                                                </Button>
                                            </>
                                        )}
                                    </td>
                                </tr>
                            ))}
                        </tbody>
                    </table>
                </div>
            </Card>

            <Dialog open={!!linking} onOpenChange={(open) => !open && setLinking(null)}>
                <DialogContent>
                    <DialogHeader>
                        <DialogTitle>Acceso de {linking?.employee.fullName} a sus liquidaciones</DialogTitle>
                    </DialogHeader>
                    {linking && (
                        <div className="space-y-2">
                            <Label htmlFor="link-user">Usuario de la empresa</Label>
                            <select
                                id="link-user"
                                className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm"
                                value={linking.userId}
                                onChange={(ev) => setLinking({ ...linking, userId: ev.target.value })}
                            >
                                <option value="">Sin usuario (no ve liquidaciones)</option>
                                {payroll.linkableUsers.map((u) => (
                                    <option key={u.id} value={u.id}>
                                        {u.fullName ? `${u.fullName} (${u.email})` : u.email}
                                    </option>
                                ))}
                            </select>
                            <p className="text-xs text-slate-500">
                                Con un usuario vinculado, el trabajador ve y descarga en Mi Portal sus liquidaciones
                                de los meses ya cerrados. Si aún no tiene usuario, invítalo desde Configuración.
                            </p>
                        </div>
                    )}
                    <DialogFooter>
                        <Button variant="outline" onClick={() => setLinking(null)}>Cancelar</Button>
                        <Button
                            disabled={payroll.linkUser.isPending}
                            onClick={async () => {
                                if (!linking) return;
                                try {
                                    await payroll.linkUser.mutateAsync({
                                        employeeId: linking.employee.id,
                                        userId: linking.userId || null,
                                    });
                                    toast.success(linking.userId ? "Usuario vinculado" : "Usuario desvinculado");
                                    setLinking(null);
                                } catch (error) {
                                    // Se queda abierto para elegir otro usuario (por ejemplo, si ya está vinculado a otra ficha).
                                    toast.error(payrollErrorMessage(error, "No se pudo guardar el vínculo"));
                                }
                            }}
                        >
                            Guardar
                        </Button>
                    </DialogFooter>
                </DialogContent>
            </Dialog>

            <Dialog open={!!editing} onOpenChange={(open) => !open && setEditing(null)}>
                <DialogContent>
                    <DialogHeader>
                        <DialogTitle>{editing?.id ? "Editar trabajador" : "Agregar trabajador"}</DialogTitle>
                    </DialogHeader>
                    {editing && (
                        <div className="grid grid-cols-2 gap-3">
                            <Field label="RUT" value={editing.input.rut}
                                onChange={(v) => setEditing({ ...editing, input: { ...editing.input, rut: v } })} />
                            <Field label="Nombre completo" value={editing.input.fullName}
                                onChange={(v) => setEditing({ ...editing, input: { ...editing.input, fullName: v } })} />
                            <Field label="Sueldo base" type="number" value={String(editing.input.baseSalary || "")}
                                onChange={(v) => setEditing({ ...editing, input: { ...editing.input, baseSalary: Number(v) } })} />
                            <Field label="Colación y movilización (no imponible)" type="number"
                                value={String(editing.input.nonTaxableAllowance ?? "")}
                                onChange={(v) => setEditing({ ...editing, input: { ...editing.input, nonTaxableAllowance: v ? Number(v) : null } })} />
                            <SelectField label="AFP" value={editing.input.afp} options={AFPS}
                                onChange={(v) => setEditing({ ...editing, input: { ...editing.input, afp: v } })} />
                            <SelectField label="Salud" value={editing.input.healthSystem} options={["FONASA", "ISAPRE"]}
                                onChange={(v) => setEditing({ ...editing, input: { ...editing.input, healthSystem: v } })} />
                            {editing.input.healthSystem === "ISAPRE" && (
                                <Field label="Plan Isapre (UF)" type="number" value={String(editing.input.healthPlanUf ?? "")}
                                    onChange={(v) => setEditing({ ...editing, input: { ...editing.input, healthPlanUf: v ? Number(v) : null } })} />
                            )}
                            <SelectField label="Contrato" value={editing.input.contractType} options={["INDEFINIDO", "PLAZO_FIJO"]}
                                onChange={(v) => setEditing({ ...editing, input: { ...editing.input, contractType: v } })} />
                            <Field label="Cargas familiares" type="number" value={String(editing.input.familyLoads ?? 0)}
                                onChange={(v) => setEditing({ ...editing, input: { ...editing.input, familyLoads: Number(v) || 0 } })} />
                        </div>
                    )}
                    <DialogFooter>
                        <Button variant="outline" onClick={() => setEditing(null)}>Cancelar</Button>
                        <Button onClick={handleSaveEmployee} disabled={payroll.saveEmployee.isPending}>Guardar</Button>
                    </DialogFooter>
                </DialogContent>
            </Dialog>
        </div>
    );
}

function Kpi({ label, value, hint }: { label: string; value: string; hint?: string }) {
    return (
        <Card className="shadow-sm">
            <CardContent className="pt-6 space-y-1">
                <p className="text-sm font-medium text-slate-500">{label}</p>
                <p className="text-2xl font-bold text-slate-900">{value}</p>
                {hint && <p className="text-xs text-slate-500">{hint}</p>}
            </CardContent>
        </Card>
    );
}

function Field({ label, value, onChange, type = "text" }: {
    label: string; value: string; onChange: (v: string) => void; type?: string;
}) {
    const id = label.toLowerCase().replace(/[^a-z]+/g, "-");
    return (
        <div>
            <Label htmlFor={id}>{label}</Label>
            <Input id={id} type={type} value={value} onChange={(e) => onChange(e.target.value)} />
        </div>
    );
}

function SelectField({ label, value, options, onChange }: {
    label: string; value: string; options: string[]; onChange: (v: string) => void;
}) {
    return (
        <div>
            <Label>{label}</Label>
            <select className="h-10 w-full rounded-md border border-input bg-background px-3 text-sm"
                value={value} onChange={(e) => onChange(e.target.value)}>
                {options.map((o) => <option key={o} value={o}>{o.replace("_", " ")}</option>)}
            </select>
        </div>
    );
}
