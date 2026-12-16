"use client";

import { useQuery } from "@tanstack/react-query";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { FileText, AlertCircle } from "lucide-react";
import { formatCLP } from "@/lib/formatters";
import { accountingService } from "../services/accounting.service";

interface F29PreviewProps {
    /** Período a calcular, en formato AAAA-MM. */
    period: string;
}

const formatRate = (rate: number) =>
    `${rate.toLocaleString("es-CL", { maximumFractionDigits: 3 })} %`;

/**
 * Vista previa del F29 con los montos que calcula el backend a partir de las facturas y la nómina
 * del período. La declaración se hace en sii.cl: el envío electrónico no está implementado.
 */
export const F29Preview = ({ period }: F29PreviewProps) => {
    const { data: report, isLoading, error } = useQuery({
        queryKey: ["f29-preview", period],
        queryFn: () => accountingService.getF29Preview(period),
        enabled: /^\d{4}-\d{2}$/.test(period),
        staleTime: 60000,
    });

    if (isLoading) {
        return <div className="animate-pulse h-64 bg-gray-100 rounded-lg" aria-label="Cargando F29" />;
    }
    if (error) {
        return (
            <div className="p-4 bg-red-50 border border-red-200 rounded-lg flex items-center gap-2 text-red-800">
                <AlertCircle className="h-4 w-4" />
                No se pudo calcular el F29 de {period}.
            </div>
        );
    }
    if (!report) return null;

    const rows: { code: string; label: string; amount: number; strong?: boolean }[] = [
        { code: "538", label: "Débito fiscal IVA", amount: report.vatDebit },
        { code: "520", label: "Crédito fiscal IVA", amount: report.vatCredit },
        report.vatPayable > 0
            ? { code: "89", label: "IVA determinado a pagar", amount: report.vatPayable }
            : { code: "77", label: "Remanente de crédito fiscal", amount: report.vatRecoverable },
        { code: "151", label: "Retención de honorarios", amount: report.feeWithholding },
        { code: "48", label: "Impuesto único de segunda categoría", amount: report.payrollTaxWithholding },
        { code: "563", label: "Base del PPM (ingresos brutos del mes)", amount: report.ppmBase },
        { code: "62", label: `PPM neto determinado (tasa ${formatRate(report.ppmRate)}, código 115)`, amount: report.ppmAmount },
        { code: "91", label: "Total a pagar", amount: report.totalPayable, strong: true },
    ];

    return (
        <Card>
            <CardHeader>
                <CardTitle className="flex items-center gap-2">
                    <FileText className="h-5 w-5" />
                    Vista previa F29 · {period}
                </CardTitle>
                <CardDescription>
                    Calculado con las facturas y la nómina registradas. Declara en sii.cl con estos montos; el
                    sistema todavía no envía el F29.
                </CardDescription>
            </CardHeader>
            <CardContent>
                <table className="w-full text-sm">
                    <thead>
                        <tr className="text-left text-muted-foreground border-b">
                            <th className="py-2 w-16">Código</th>
                            <th className="py-2">Concepto</th>
                            <th className="py-2 text-right">Monto</th>
                        </tr>
                    </thead>
                    <tbody>
                        {rows.map((row) => (
                            <tr key={row.code} className={`border-b last:border-0 ${row.strong ? "font-semibold" : ""}`}>
                                <td className="py-2 tabular-nums">{row.code}</td>
                                <td className="py-2">{row.label}</td>
                                <td className="py-2 text-right tabular-nums">{formatCLP(row.amount)}</td>
                            </tr>
                        ))}
                    </tbody>
                </table>
                <p className="text-xs text-muted-foreground mt-3">
                    El PPM usa la tasa del régimen configurado en la empresa. Para Pro Pyme General la tasa
                    legal es 0,125 % entre agosto de 2025 y diciembre de 2027 (Circular SII 53/2025), salvo que
                    el contador fije otra.
                </p>
            </CardContent>
        </Card>
    );
};
