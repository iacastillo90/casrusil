"use client";

import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { formatCLP } from "@/lib/formatters";
import { getTrialBalance } from "@/features/accounting/utils/trialBalance";

const COLUMNS = [
    { key: "debits", label: "Débitos" },
    { key: "credits", label: "Créditos" },
    { key: "debitBalance", label: "Deudor" },
    { key: "creditBalance", label: "Acreedor" },
    { key: "assets", label: "Activo" },
    { key: "liabilities", label: "Pasivo" },
    { key: "losses", label: "Pérdida" },
    { key: "gains", label: "Ganancia" },
] as const;

const today = () => new Date().toISOString().slice(0, 10);
const startOfYear = () => `${new Date().getFullYear()}-01-01`;

/** Balance tributario de ocho columnas del Libro de Inventarios y Balances. */
export default function TrialBalancePage() {
    const [from, setFrom] = useState(startOfYear);
    const [to, setTo] = useState(today);
    const { data, isLoading, error } = useQuery({
        queryKey: ["trial-balance", from, to],
        queryFn: () => getTrialBalance(from, to),
        enabled: Boolean(from && to && from <= to),
    });

    return (
        <div className="space-y-6">
            <div className="flex flex-wrap items-center justify-between gap-4">
                <h1 className="text-3xl font-bold tracking-tight">Balance de 8 columnas</h1>
                <div className="flex items-center gap-3 text-sm">
                    <label className="flex items-center gap-2">
                        Desde
                        <input type="date" value={from} onChange={(e) => setFrom(e.target.value)} className="border rounded px-2 py-1" />
                    </label>
                    <label className="flex items-center gap-2">
                        Hasta
                        <input type="date" value={to} onChange={(e) => setTo(e.target.value)} className="border rounded px-2 py-1" />
                    </label>
                </div>
            </div>
            <Card>
                <CardHeader>
                    <CardTitle>Sumas, saldos, inventario y resultados</CardTitle>
                    <CardDescription>
                        Sin los asientos de cierre de período. {data && (data.balanced
                            ? "Cuadra."
                            : "No cuadra: revisa los asientos del rango.")}
                    </CardDescription>
                </CardHeader>
                <CardContent className="overflow-x-auto">
                    {isLoading && <div className="animate-pulse h-40 bg-gray-100 rounded-lg" aria-label="Cargando balance" />}
                    {error && <p className="text-red-700 text-sm">No se pudo calcular el balance del rango.</p>}
                    {data && (
                        <table className="w-full text-sm">
                            <thead>
                                <tr className="text-left text-muted-foreground border-b">
                                    <th className="py-2 pr-2">Cuenta</th>
                                    {COLUMNS.map((c) => <th key={c.key} className="py-2 px-2 text-right">{c.label}</th>)}
                                </tr>
                            </thead>
                            <tbody>
                                {data.rows.map((row) => (
                                    <tr key={row.code} className="border-b">
                                        <td className="py-1.5 pr-2"><span className="tabular-nums text-muted-foreground mr-2">{row.code}</span>{row.name}</td>
                                        {COLUMNS.map((c) => (
                                            <td key={c.key} className="py-1.5 px-2 text-right tabular-nums">{row[c.key] ? formatCLP(row[c.key]) : ""}</td>
                                        ))}
                                    </tr>
                                ))}
                                <tr className="font-semibold border-t-2">
                                    <td className="py-2 pr-2">Totales</td>
                                    {COLUMNS.map((c) => <td key={c.key} className="py-2 px-2 text-right tabular-nums">{formatCLP(data.totals[c.key])}</td>)}
                                </tr>
                                <tr>
                                    <td className="py-2 pr-2">{data.result >= 0 ? "Utilidad del ejercicio" : "Pérdida del ejercicio"}</td>
                                    <td colSpan={8} className="py-2 px-2 text-right tabular-nums font-semibold">{formatCLP(Math.abs(data.result))}</td>
                                </tr>
                            </tbody>
                        </table>
                    )}
                </CardContent>
            </Card>
        </div>
    );
}
