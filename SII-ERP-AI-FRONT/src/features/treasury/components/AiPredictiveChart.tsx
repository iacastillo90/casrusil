import React from 'react';
import { useAiForecast } from '../hooks/useTreasury';
import { Card, CardHeader, CardTitle, CardContent } from '@/components/ui/card';
import { AlertCircle, TrendingDown, TrendingUp, Activity, Info } from 'lucide-react';
import { ComposedChart, Bar, Line, XAxis, YAxis, CartesianGrid, Tooltip, Legend, ResponsiveContainer, ReferenceLine } from 'recharts';
import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert';
import { formatCLP } from '@/lib/formatters';
import { ErrorState } from '@/features/accounting/components/DataStates';

const num = (value: number | null | undefined) => Number(value ?? 0);

/** "3 documentos. " a partir de un número o de una lista (B34). */
function unpostedCount(documents: number | unknown[] | null | undefined): string {
    const count = Array.isArray(documents) ? documents.length : Number(documents ?? 0);
    if (!Number.isFinite(count) || count <= 0) return '';
    return count === 1 ? '1 documento. ' : `${count} documentos. `;
}

/**
 * Proyección de tesorería. Desde #56 (B17) sale de datos reales: saldo de Caja
 * y Banco y documentos por cobrar y pagar con vencimiento. Si no hay datos, el
 * backend lo dice (`dataAvailable=false`) y se muestra su mensaje.
 */
export const AiPredictiveChart = () => {
    const { data: forecast, isLoading, error, refetch, isFetching } = useAiForecast(30);

    if (isLoading) {
        return <div className="h-64 flex items-center justify-center text-muted-foreground">Calculando la proyección de caja…</div>;
    }

    if (error) {
        return (
            <ErrorState
                title="No se pudo calcular la proyección"
                message={error instanceof Error ? error.message : 'Error desconocido'}
                onRetry={() => refetch()}
                retrying={isFetching}
            />
        );
    }

    if (!forecast) return null;

    if (forecast.dataAvailable === false) {
        return (
            <Alert role="note" data-testid="forecast-no-data">
                <Info className="h-4 w-4" />
                <AlertTitle>Sin datos para proyectar</AlertTitle>
                <AlertDescription>
                    {forecast.message ??
                        'No hay saldos de caja o banco ni documentos por cobrar o pagar con vencimiento.'}
                </AlertDescription>
            </Alert>
        );
    }

    const points = (forecast.dailyForecast ?? []).map((point) => ({
        date: point.date,
        saldo: num(point.estimatedAmount),
        cobros: num(point.inflows),
        pagos: -num(point.outflows),
    }));
    const positive = forecast.trend === 'POSITIVE';

    return (
        <div className="space-y-6">
            {forecast.message ? (
                <p className="text-sm text-muted-foreground" data-testid="forecast-message">{forecast.message}</p>
            ) : null}

            <div className="grid grid-cols-1 gap-4 md:grid-cols-4">
                <Card>
                    <CardHeader className="pb-2">
                        <CardTitle className="text-sm text-muted-foreground">Saldo actual (caja y banco)</CardTitle>
                    </CardHeader>
                    <CardContent>
                        <div className="text-2xl font-bold tabular-nums">{formatCLP(num(forecast.currentLiquidity))}</div>
                    </CardContent>
                </Card>
                <Card>
                    <CardHeader className="pb-2">
                        <CardTitle className="text-sm text-muted-foreground">Saldo proyectado a 30 días</CardTitle>
                    </CardHeader>
                    <CardContent className="flex items-center justify-between">
                        <div className="text-2xl font-bold tabular-nums">{formatCLP(num(forecast.predictedLiquidity))}</div>
                        {positive ? (
                            <TrendingUp className="h-6 w-6 text-green-500" aria-label="Al alza" />
                        ) : (
                            <TrendingDown className="h-6 w-6 text-red-500" aria-label="A la baja" />
                        )}
                    </CardContent>
                </Card>
                <Card>
                    <CardHeader className="pb-2">
                        <CardTitle className="text-sm text-muted-foreground">Cobros esperados</CardTitle>
                    </CardHeader>
                    <CardContent>
                        <div className="text-2xl font-bold tabular-nums">{formatCLP(num(forecast.expectedInflows))}</div>
                        {num(forecast.overdueReceivables) > 0 ? (
                            <p className="text-xs text-muted-foreground">
                                Incluye {formatCLP(num(forecast.overdueReceivables))} vencidos
                            </p>
                        ) : null}
                    </CardContent>
                </Card>
                <Card>
                    <CardHeader className="pb-2">
                        <CardTitle className="text-sm text-muted-foreground">Pagos esperados</CardTitle>
                    </CardHeader>
                    <CardContent>
                        <div className="text-2xl font-bold tabular-nums">{formatCLP(num(forecast.expectedOutflows))}</div>
                        {num(forecast.overduePayables) > 0 ? (
                            <p className="text-xs text-muted-foreground">
                                Incluye {formatCLP(num(forecast.overduePayables))} vencidos
                            </p>
                        ) : null}
                    </CardContent>
                </Card>
            </div>

            {num(forecast.unpostedReceivables) > 0 || num(forecast.unpostedPayables) > 0 ? (
                <div
                    className="rounded-md border bg-muted/40 p-4 text-sm"
                    data-testid="sin-contabilizar"
                >
                    <p className="font-medium">Documentos sin contabilizar (no se suman al saldo)</p>
                    <p className="mt-1 text-muted-foreground">
                        {unpostedCount(forecast.unpostedDocuments)}
                        {num(forecast.unpostedReceivables) > 0
                            ? `Por cobrar ${formatCLP(num(forecast.unpostedReceivables))}. `
                            : ''}
                        {num(forecast.unpostedPayables) > 0
                            ? `Por pagar ${formatCLP(num(forecast.unpostedPayables))}. `
                            : ''}
                        Entran a la proyección cuando tengan su asiento (por ejemplo, cuando el SII los acepte).
                    </p>
                </div>
            ) : null}

            {forecast.riskAlerts?.length > 0 && (
                <div className="flex gap-3 rounded-md border border-red-200 bg-red-50 p-4 text-red-700">
                    <AlertCircle className="h-5 w-5 shrink-0" />
                    <ul className="list-inside list-disc text-sm">
                        {forecast.riskAlerts.map((alert, idx) => (
                            <li key={idx}>{alert}</li>
                        ))}
                    </ul>
                </div>
            )}

            <Card>
                <CardHeader>
                    <CardTitle className="flex items-center text-lg">
                        <Activity className="mr-2 h-5 w-5 text-indigo-600" />
                        Flujo de caja proyectado
                    </CardTitle>
                </CardHeader>
                <CardContent>
                    <div className="h-[300px] w-full">
                        <ResponsiveContainer width="100%" height="100%" debounce={50}>
                            <ComposedChart data={points}>
                                <CartesianGrid strokeDasharray="3 3" vertical={false} />
                                <XAxis dataKey="date" tick={{ fontSize: 12 }} tickFormatter={(val: string) => val.substring(5)} />
                                <YAxis tick={{ fontSize: 12 }} width={90} tickFormatter={(val: number) => formatCLP(val)} />
                                <Tooltip formatter={(value: number) => formatCLP(Math.abs(value))} />
                                <Legend />
                                <ReferenceLine y={0} stroke="red" strokeDasharray="3 3" />
                                <Bar dataKey="cobros" name="Cobros del día" fill="#10b981" isAnimationActive={false} />
                                <Bar dataKey="pagos" name="Pagos del día" fill="#ef4444" isAnimationActive={false} />
                                <Line type="monotone" dataKey="saldo" name="Saldo proyectado" stroke="#4f46e5" strokeWidth={2} dot={false} isAnimationActive={false} />
                            </ComposedChart>
                        </ResponsiveContainer>
                    </div>
                    {num(forecast.documentsBeyondHorizon) > 0 ? (
                        <p className="mt-2 text-xs text-muted-foreground">
                            {forecast.documentsBeyondHorizon} documento(s) abiertos vencen después de los 30 días y no
                            entran en este gráfico.
                        </p>
                    ) : null}
                    {forecast.source ? (
                        <p className="mt-1 text-xs text-muted-foreground">Fuente: {forecast.source}</p>
                    ) : null}
                </CardContent>
            </Card>
        </div>
    );
};
