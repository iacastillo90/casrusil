"use client";

import { toast } from "sonner";
import { useState } from "react";
import { motion, AnimatePresence } from "framer-motion";
import {
    Bot, CheckCircle2, XCircle, AlertTriangle,
    CalendarRange, FileSpreadsheet,
    Loader2, Sparkles, PieChart, Landmark, ArrowRight,
    RefreshCw, FileBadge,
    Clock, ShieldCheck
} from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle, CardDescription } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Progress } from "@/components/ui/progress";
import { cn } from "@/lib/utils";
import { formatCLP } from "@/lib/formatters";
import { usePeriodClose } from "@/features/period_close/hooks/usePeriodClose";
import { calculateF22, AnnualCloseResult } from "@/features/annual_close/annualClose";

type StepStatus = "pending" | "running" | "done" | "warning" | "error";

interface AuditMessage {
    type: "info" | "warning" | "success" | "error";
    text: string;
}

interface AnnualCloseStep {
    id: string;
    title: string;
    description: string;
    icon: React.ElementType;
    status: StepStatus;
    messages: AuditMessage[];
    dataPreview?: React.ReactNode;
}

const INITIAL_STEPS: AnnualCloseStep[] = [
    {
        id: "audit",
        title: "Auditoría de 12 Meses",
        description: "Verifica que los 12 períodos del año comercial estén cerrados y conciliados.",
        icon: CalendarRange,
        status: "pending",
        messages: [],
    },
    {
        id: "rli",
        title: "Determinación RLI (Renta Líquida Imponible)",
        description: "Cálculo de ajustes agregados y deducidos tributarios sobre el resultado financiero.",
        icon: FileSpreadsheet,
        status: "pending",
        messages: [],
    },
    {
        id: "idpc",
        title: "Cálculo del IDPC (Primera Categoría)",
        description: "Determinación del Impuesto de Primera Categoría según el régimen tributario.",
        icon: Landmark,
        status: "pending",
        messages: [],
    },
    {
        id: "distribution",
        title: "Distribución de Utilidades",
        description: "Retiros y dividendos a los socios: los define el contador, el sistema no los propone.",
        icon: PieChart,
        status: "pending",
        messages: [],
    },
    {
        id: "f22",
        title: "Borrador F22",
        description: "IDPC menos los PPM pagados en el año: monto a pagar o a devolver.",
        icon: FileBadge,
        status: "pending",
        messages: [],
    },
];

export default function AnnualClosePage() {
    const [year, setYear] = useState<number>(() => new Date().getFullYear());
    const [steps, setSteps] = useState<AnnualCloseStep[]>(INITIAL_STEPS);
    const [isRunning, setIsRunning] = useState(false);
    const [result, setResult] = useState<AnnualCloseResult | null>(null);
    const [aiChat, setAiChat] = useState<{ role: "ai" | "system"; text: string }[]>([
        { role: "ai", text: "Reviso los 12 meses del ejercicio y preparo el borrador del F22 con el régimen tributario configurado en la empresa. La declaración se presenta en sii.cl." }
    ]);

    const completedSteps = steps.filter(s => s.status === "done" || s.status === "warning").length;
    const progress = Math.round((completedSteps / INITIAL_STEPS.length) * 100);

    const { auditPeriod } = usePeriodClose();

    const setStep = (id: string, status: StepStatus, messages: AuditMessage[]) =>
        setSteps(prev => prev.map(s => (s.id === id ? { ...s, status, messages } : s)));

    const runAnalysis = async () => {
        setIsRunning(true);
        setResult(null);
        setSteps(INITIAL_STEPS.map(s => ({ ...s, status: "running", messages: [] })));
        setAiChat(prev => [...prev, { role: "system", text: `Calculando el año comercial ${year}...` }]);

        try {
            const audit = await auditPeriod.mutateAsync({ year, month: 12 });
            const issues = audit.issuesFound ?? [];
            setStep("audit", issues.length > 0 ? "warning" : "done", issues.length > 0
                ? issues.map(text => ({ type: "warning" as const, text }))
                : [{ type: "success", text: "Diciembre sin observaciones." }]);
            if (audit.aiRecommendation) {
                setAiChat(prev => [...prev, { role: "ai", text: audit.aiRecommendation }]);
            }
        } catch {
            setStep("audit", "error", [{ type: "error", text: "No se pudo revisar diciembre." }]);
        }

        try {
            const f22 = await calculateF22(year);
            setResult(f22);
            setStep("rli", "done", [
                { type: "info", text: `Resultado financiero: ${formatCLP(f22.financialResult)}` },
                { type: "info", text: `Agregados: ${formatCLP(f22.totalAdditions)} · Deducciones: ${formatCLP(f22.totalDeductions)}` },
                { type: "success", text: `Renta líquida imponible: ${formatCLP(f22.rli)}` },
            ]);
            setStep("idpc", "done", [{ type: "success", text: `Impuesto de primera categoría: ${formatCLP(f22.calculatedTax)}` }]);
            setStep("distribution", "warning", [{ type: "info", text: "Pendiente del contador: retiros y dividendos del año." }]);
            setStep("f22", "done", [
                { type: "info", text: `PPM pagados en el año: ${formatCLP(f22.totalPPM)}` },
                {
                    type: f22.taxToPayOrReturn >= 0 ? "warning" : "success",
                    text: f22.taxToPayOrReturn >= 0
                        ? `A pagar en abril: ${formatCLP(f22.taxToPayOrReturn)}`
                        : `A devolver: ${formatCLP(-f22.taxToPayOrReturn)}`,
                },
            ]);
            setAiChat(prev => [...prev, { role: "ai", text: "Borrador listo. Revísalo con tu contador antes de declarar en sii.cl." }]);
        } catch {
            ["rli", "idpc", "distribution", "f22"].forEach(id =>
                setStep(id, "error", [{ type: "error", text: "No se pudo calcular el F22." }]));
            toast.error("No se pudo calcular el borrador del F22.");
        }
        setIsRunning(false);
    };

    const statusConfig: Record<StepStatus, { color: string; label: string; icon: React.ElementType }> = {
        pending: { color: "text-slate-400 bg-slate-100", label: "Pendiente", icon: Clock },
        running: { color: "text-blue-600 bg-blue-50 animate-pulse", label: "Analizando...", icon: Loader2 },
        done: { color: "text-emerald-700 bg-emerald-50", label: "OK", icon: CheckCircle2 },
        warning: { color: "text-amber-700 bg-amber-50", label: "Ajuste Sugerido", icon: AlertTriangle },
        error: { color: "text-red-700 bg-red-50", label: "Error", icon: XCircle },
    };

    return (
        <div className="space-y-6 p-6 max-w-6xl mx-auto animate-in fade-in duration-500">
            {/* Header */}
            <div className="flex justify-between items-start">
                <div>
                    <div className="flex items-center gap-3 mb-2">
                        <div className="p-2 bg-purple-100 rounded-xl">
                            <Bot className="h-7 w-7 text-purple-600" />
                        </div>
                        <div>
                            <h1 className="text-2xl font-bold tracking-tight">Cierre de Año Asistido por IA (F22)</h1>
                            <label className="text-muted-foreground text-sm flex items-center gap-2">
                                Ejercicio comercial
                                <input
                                    type="number"
                                    min={2020}
                                    max={new Date().getFullYear()}
                                    value={year}
                                    onChange={(e) => e.target.value && setYear(Number(e.target.value))}
                                    className="border rounded px-2 py-0.5 w-24 font-semibold text-slate-700"
                                    disabled={isRunning}
                                />
                            </label>
                        </div>
                    </div>
                </div>
                <Badge variant="outline" className="text-slate-600 text-sm px-3 py-1.5">
                    <RefreshCw className="w-3 h-3 mr-1.5" /> Borrador, no se envía al SII
                </Badge>
            </div>

            {/* Progress Bar */}
            {(isRunning || completedSteps > 0) && (
                <motion.div initial={{ opacity: 0, y: -10 }} animate={{ opacity: 1, y: 0 }}>
                    <Card className="border-purple-100 bg-gradient-to-r from-purple-50 to-indigo-50">
                        <CardContent className="pt-4 pb-4">
                            <div className="flex justify-between text-sm font-medium text-purple-800 mb-2">
                                <span className="flex items-center gap-2">
                                    <Sparkles className="w-4 h-4" /> Operación Renta en Progreso
                                </span>
                                <span>{completedSteps}/{INITIAL_STEPS.length} tareas completadas</span>
                            </div>
                            <Progress value={progress} className="h-2 bg-purple-100 [&>div]:bg-purple-600" />
                        </CardContent>
                    </Card>
                </motion.div>
            )}

            <div className="grid grid-cols-1 lg:grid-cols-5 gap-6">
                {/* Steps Panel */}
                <div className="lg:col-span-3 space-y-4">
                    {steps.map((step, index) => {
                        const config = statusConfig[step.status];
                        const StepIcon = step.icon;
                        const StatusIcon = config.icon;

                        return (
                            <motion.div
                                key={step.id}
                                initial={{ opacity: 0, x: -20 }}
                                animate={{ opacity: 1, x: 0 }}
                                transition={{ delay: index * 0.07 }}
                            >
                                <Card className={cn(
                                    "border transition-all duration-300",
                                    step.status === "running" && "border-blue-300 shadow-blue-100 shadow-md",
                                    step.status === "warning" && "border-amber-200",
                                    step.status === "done" && "border-emerald-200",
                                )}>
                                    <CardHeader className="pb-2 pt-4">
                                        <div className="flex items-center justify-between">
                                            <div className="flex items-center gap-3">
                                                <div className={cn("w-9 h-9 rounded-lg flex items-center justify-center", config.color)}>
                                                    {step.status === "running" ? (
                                                        <Loader2 className="w-4 h-4 animate-spin" />
                                                    ) : (
                                                        <StepIcon className="w-4 h-4" />
                                                    )}
                                                </div>
                                                <div>
                                                    <CardTitle className="text-base">{step.title}</CardTitle>
                                                    <CardDescription className="text-xs mt-0.5">{step.description}</CardDescription>
                                                </div>
                                            </div>
                                            <Badge variant="outline" className={cn("text-xs", config.color)}>
                                                <StatusIcon className="w-3 h-3 mr-1" />
                                                {config.label}
                                            </Badge>
                                        </div>
                                    </CardHeader>

                                    <AnimatePresence>
                                        {step.messages.length > 0 && (
                                            <motion.div
                                                initial={{ opacity: 0, height: 0 }}
                                                animate={{ opacity: 1, height: "auto" }}
                                                exit={{ opacity: 0, height: 0 }}
                                            >
                                                <CardContent className="pt-0 pb-3">
                                                    <div className="border-t border-slate-100 pt-3 space-y-1.5">
                                                        {step.messages.map((msg, i) => (
                                                            <p key={i} className={cn(
                                                                "text-xs font-mono rounded px-2 py-1",
                                                                msg.type === "success" && "text-emerald-700 bg-emerald-50",
                                                                msg.type === "warning" && "text-amber-700 bg-amber-50",
                                                                msg.type === "info" && "text-blue-700 bg-blue-50",
                                                                msg.type === "error" && "text-red-700 bg-red-50",
                                                            )}>
                                                                {msg.text}
                                                            </p>
                                                        ))}
                                                    </div>

                                                    {/* Data Preview block if available */}
                                                    {step.dataPreview}
                                                    
                                                </CardContent>
                                            </motion.div>
                                        )}
                                    </AnimatePresence>
                                </Card>
                            </motion.div>
                        );
                    })}

                    {/* Action Buttons */}
                    <div className="flex gap-3 pt-2">
                        {!isRunning && (
                            <Button
                                className="w-full bg-purple-600 hover:bg-purple-700 gap-2"
                                onClick={runAnalysis}
                            >
                                <Bot className="w-4 h-4" />
                                {result ? "Recalcular" : `Calcular borrador F22 ${year}`}
                                <ArrowRight className="w-4 h-4 ml-auto" />
                            </Button>
                        )}

                        {isRunning && (
                            <Button className="w-full bg-purple-400 cursor-not-allowed gap-2" disabled>
                                <Loader2 className="w-4 h-4 animate-spin" /> Procesando año contable...
                            </Button>
                        )}
                    </div>
                </div>

                {/* AI Chat Panel */}
                <div className="lg:col-span-2">
                    <Card className="h-full flex flex-col border-slate-200 shadow-sm sticky top-6">
                        <CardHeader className="border-b border-slate-100 bg-gradient-to-r from-purple-600 to-indigo-700 text-white rounded-t-xl">
                            <CardTitle className="text-base flex items-center gap-2">
                                <Sparkles className="w-4 h-4 text-purple-200" />
                                Asistente IA — Cierre Anual
                            </CardTitle>
                            <CardDescription className="text-purple-200 text-xs">
                                Preparación Tributaria F22
                            </CardDescription>
                        </CardHeader>
                        <CardContent className="flex-1 overflow-y-auto p-4 space-y-3 bg-slate-50 max-h-[600px]">
                            {aiChat.map((msg, i) => (
                                <motion.div
                                    key={i}
                                    initial={{ opacity: 0, y: 10 }}
                                    animate={{ opacity: 1, y: 0 }}
                                    className={cn(
                                        "flex gap-2 max-w-full",
                                        msg.role === "system" && "justify-center"
                                    )}
                                >
                                    {msg.role === "ai" && (
                                        <div className="w-7 h-7 rounded-full bg-purple-100 flex items-center justify-center shrink-0 mt-0.5">
                                            <Bot className="w-4 h-4 text-purple-600" />
                                        </div>
                                    )}
                                    <div className={cn(
                                        "rounded-xl px-3 py-2 text-sm leading-relaxed",
                                        msg.role === "ai" && "bg-white border border-slate-200 text-slate-700 shadow-sm",
                                        msg.role === "system" && "bg-slate-200 text-slate-500 text-xs px-4 py-1.5 rounded-full"
                                    )}>
                                        {msg.text}
                                    </div>
                                </motion.div>
                            ))}
                        </CardContent>
                        <div className="p-3 border-t border-slate-100 bg-white rounded-b-xl">
                            <div className="flex items-center gap-2 text-xs text-slate-400">
                                <ShieldCheck className="w-4 h-4 text-emerald-500" />
                                <span>Tasas de la Circular SII 53/2025 · revisión del contador</span>
                            </div>
                        </div>
                    </Card>
                </div>
            </div>
        </div>
    );
}
