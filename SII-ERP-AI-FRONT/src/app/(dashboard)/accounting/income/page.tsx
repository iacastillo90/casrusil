'use client';

import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { startOfMonth, endOfMonth } from 'date-fns';
import { accountingService } from '@/features/accounting/services/accounting.service';
import { PageHeader } from '@/features/accounting/components/PageHeader';
import { ErrorState, TableSkeleton } from '@/features/accounting/components/DataStates';
import { SmartPeriodSelector, PeriodRange } from '@/components/shared/SmartPeriodSelector';
import { Card, CardContent } from '@/components/ui/card';
import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert';
import { formatCLP } from '@/lib/formatters';
import { AlertTriangle } from 'lucide-react';

const margin = (value: number) =>
    `${new Intl.NumberFormat('es-CL', { minimumFractionDigits: 1, maximumFractionDigits: 1 }).format(value)}%`;

function MarginCard({ label, value, formula }: { label: string; value: number; formula: string }) {
    return (
        <Card>
            <CardContent className="p-6">
                <p className="text-sm font-medium text-muted-foreground">{label}</p>
                <p className="mt-1 text-3xl font-bold font-mono tabular-nums">{margin(value)}</p>
                <p className="mt-1 text-xs text-muted-foreground">{formula}</p>
            </CardContent>
        </Card>
    );
}

function SubtotalRow({ label, value }: { label: string; value: number }) {
    return (
        <tr className="border-t bg-muted/50 font-medium first:border-t-0">
            <td className="p-4">{label}</td>
            <td className="p-4 text-right font-mono tabular-nums">{formatCLP(value)}</td>
        </tr>
    );
}

function DetailRow({ label, value, negative = false }: { label: string; value: number; negative?: boolean }) {
    return (
        <tr className="border-t">
            <td className="p-4 pl-8 text-muted-foreground">{label}</td>
            <td
                className={`p-4 text-right font-mono tabular-nums ${negative && value !== 0 ? 'text-destructive' : ''}`}
            >
                {formatCLP(value)}
            </td>
        </tr>
    );
}

export default function IncomeStatementPage() {
    const [period, setPeriod] = useState<PeriodRange>({
        from: startOfMonth(new Date()),
        to: endOfMonth(new Date()),
        mode: 'MONTH',
    });

    const { data, isLoading, error, refetch, isFetching } = useQuery({
        queryKey: ['income-statement', period.from, period.to],
        queryFn: () => accountingService.getIncomeStatement(period.from, period.to),
    });

    return (
        <div className="space-y-6">
            <PageHeader
                title="Estado de resultados"
                description="Rendimiento económico del período seleccionado, con la cascada de ingresos, costos y gastos."
                actions={<SmartPeriodSelector value={period} onChange={setPeriod} />}
            />

            {error ? (
                <ErrorState
                    message={
                        error instanceof Error
                            ? `${error.message} El endpoint genera el resumen ejecutivo con IA; si el proveedor no tiene credenciales válidas, el backend responde 500.`
                            : 'Error desconocido'
                    }
                    onRetry={() => refetch()}
                    retrying={isFetching}
                />
            ) : isLoading ? (
                <TableSkeleton rows={6} cols={3} />
            ) : data ? (
                <div className="space-y-6">
                    {data.warnings.length > 0 && (
                        <Alert className="border-warning-subtle-foreground/30 bg-warning-subtle text-warning-subtle-foreground">
                            <AlertTriangle aria-hidden="true" className="h-4 w-4" />
                            <AlertTitle>Revisa antes de usar estas cifras</AlertTitle>
                            <AlertDescription>
                                <ul className="mt-1 list-disc space-y-1 pl-4">
                                    {data.warnings.map((warning) => (
                                        <li key={warning}>{warning}</li>
                                    ))}
                                </ul>
                            </AlertDescription>
                        </Alert>
                    )}

                    <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-4">
                        <Card className="border-l-4 border-l-primary">
                            <CardContent className="p-6">
                                <p className="text-sm font-medium text-muted-foreground">
                                    Utilidad neta
                                </p>
                                <p
                                    className={`mt-1 text-3xl font-bold font-mono tabular-nums ${
                                        data.netIncome >= 0 ? 'text-success' : 'text-destructive'
                                    }`}
                                >
                                    {formatCLP(data.netIncome)}
                                </p>
                                <p className="mt-1 text-xs text-muted-foreground">Antes de impuesto</p>
                            </CardContent>
                        </Card>
                        <MarginCard
                            label="Margen bruto"
                            value={data.grossMargin}
                            formula="Utilidad bruta / ingresos operacionales"
                        />
                        <MarginCard
                            label="Margen operacional"
                            value={data.operatingMargin}
                            formula="Resultado operacional / ingresos operacionales"
                        />
                        <MarginCard
                            label="Margen neto"
                            value={data.netMargin}
                            formula="Utilidad neta / ingresos operacionales"
                        />
                    </div>

                    <Card>
                        <CardContent className="p-0">
                            <table className="w-full text-sm">
                                <caption className="sr-only">
                                    Estado de resultados del período
                                </caption>
                                <tbody>
                                    <SubtotalRow label="Ingresos operacionales" value={data.totalRevenue} />
                                    <DetailRow label="(−) Costo de ventas" value={data.cogs} negative />
                                    <SubtotalRow label="Utilidad bruta" value={data.grossProfit} />
                                    <DetailRow
                                        label="(−) Gastos de operación"
                                        value={data.adminExpenses}
                                        negative
                                    />
                                    <SubtotalRow label="Resultado operacional" value={data.operatingIncome} />
                                    <DetailRow
                                        label="(+) Ingresos no operacionales"
                                        value={data.nonOperatingIncome}
                                    />
                                    {data.unclassifiedIncome !== 0 && (
                                        <DetailRow
                                            label="(+) Ingresos por clasificar (pendientes de reclasificar)"
                                            value={data.unclassifiedIncome}
                                        />
                                    )}
                                    <tr className="border-t-2 bg-muted font-semibold">
                                        <td className="p-4 text-base">Utilidad neta (antes de impuesto)</td>
                                        <td
                                            className={`p-4 text-right font-mono text-base tabular-nums ${
                                                data.netIncome >= 0
                                                    ? 'text-success'
                                                    : 'text-destructive'
                                            }`}
                                        >
                                            {formatCLP(data.netIncome)}
                                        </td>
                                    </tr>
                                </tbody>
                            </table>
                        </CardContent>
                    </Card>
                </div>
            ) : null}
        </div>
    );
}
