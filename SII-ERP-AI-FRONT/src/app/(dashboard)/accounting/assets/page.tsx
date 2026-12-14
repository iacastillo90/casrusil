'use client';

import { useState } from 'react';
import { Calculator, Cog, Monitor, Plus, Truck } from 'lucide-react';
import { toast } from 'sonner';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { Badge } from '@/components/ui/badge';
import { Progress } from '@/components/ui/progress';
import { PageHeader } from '@/features/accounting/components/PageHeader';
import { EmptyState, ErrorState, TableSkeleton } from '@/features/accounting/components/DataStates';
import { useFixedAssets, useRunDepreciation } from '@/features/accounting/hooks/useAccounting';
import { formatCLP, formatDate } from '@/lib/formatters';
import { apiErrorMessage } from '@/lib/api-errors';
import { RegisterAssetDialog, assetCategoryLabel } from '@/features/accounting/components/RegisterAssetDialog';

const categoryIcon = (category: string) => {
    switch (category) {
        case 'VEHICLE':
            return Truck;
        case 'IT':
            return Monitor;
        default:
            return Cog;
    }
};

export default function FixedAssetsPage() {
    const assets = useFixedAssets();
    const runDepreciation = useRunDepreciation();
    const [registering, setRegistering] = useState(false);

    const handleRunDepreciation = () => {
        runDepreciation.mutate(undefined, {
            onSuccess: () => toast.success('Depreciación mensual calculada y guardada.'),
            onError: (error) =>
                toast.error('No se pudo ejecutar la depreciación', {
                    description: apiErrorMessage(error),
                }),
        });
    };

    return (
        <div className="space-y-6">
            <PageHeader
                title="Activos fijos y depreciación"
                description="Ciclo de vida, valor residual y depreciación acumulada de los activos de la empresa."
                actions={
                    <div className="flex flex-wrap gap-2">
                        <Button variant="outline" onClick={() => setRegistering(true)}>
                            <Plus aria-hidden="true" className="mr-2 h-4 w-4" />
                            Nuevo activo
                        </Button>
                        <Button
                            onClick={handleRunDepreciation}
                            loading={runDepreciation.isPending}
                            disabled={!assets.data || assets.data.length === 0}
                        >
                            {!runDepreciation.isPending && (
                                <Calculator aria-hidden="true" className="mr-2 h-4 w-4" />
                            )}
                            Ejecutar depreciación mensual
                        </Button>
                    </div>
                }
            />

            {assets.error ? (
                <ErrorState
                    message={apiErrorMessage(assets.error)}
                    onRetry={() => assets.refetch()}
                    retrying={assets.isFetching}
                />
            ) : assets.isLoading ? (
                <TableSkeleton rows={3} cols={3} />
            ) : !assets.data || assets.data.length === 0 ? (
                <EmptyState
                    title="No hay activos registrados"
                    description="Cuando registres un activo fijo podrás ver acá su vida útil, depreciación acumulada y valor residual."
                    action={
                        <Button onClick={() => setRegistering(true)}>
                            <Plus aria-hidden="true" className="mr-2 h-4 w-4" />
                            Registrar el primer activo
                        </Button>
                    }
                />
            ) : (
                <div className="grid gap-4 md:grid-cols-2 lg:grid-cols-3">
                    {assets.data.map((asset) => {
                        const Icon = categoryIcon(asset.category);
                        const remainingRatio =
                            asset.initialValue > 0
                                ? Math.min(
                                      100,
                                      Math.max(0, (asset.currentValue / asset.initialValue) * 100),
                                  )
                                : 0;
                        return (
                            <Card key={asset.id} data-testid="activo-fijo">
                                <CardHeader className="flex flex-row items-start justify-between gap-3 pb-2">
                                    <div className="flex items-center gap-2">
                                        <Icon
                                            aria-hidden="true"
                                            className="h-5 w-5 text-muted-foreground"
                                        />
                                        <CardTitle className="text-base font-semibold">
                                            {asset.name}
                                        </CardTitle>
                                    </div>
                                    <Badge variant="outline">{assetCategoryLabel(asset.category)}</Badge>
                                </CardHeader>
                                <CardContent className="space-y-3 text-sm">
                                    <div className="flex justify-between gap-4">
                                        <span className="text-muted-foreground">Vida útil</span>
                                        <span>{asset.usefulLifeMonths} meses · lineal</span>
                                    </div>
                                    <div className="flex justify-between gap-4">
                                        <span className="text-muted-foreground">Adquisición</span>
                                        <span>{formatDate(asset.acquisitionDate)}</span>
                                    </div>
                                    <div className="flex justify-between gap-4">
                                        <span className="text-muted-foreground">Valor de compra</span>
                                        <span className="font-mono tabular-nums">
                                            {formatCLP(asset.initialValue)}
                                        </span>
                                    </div>
                                    <div className="flex justify-between gap-4">
                                        <span className="text-muted-foreground">
                                            Depreciación acumulada
                                        </span>
                                        <span className="font-mono tabular-nums">
                                            {formatCLP(asset.accumulatedDepreciation)}
                                        </span>
                                    </div>
                                    <div className="flex justify-between gap-4 border-t pt-2">
                                        <span className="text-muted-foreground">
                                            Valor residual actual
                                        </span>
                                        <span className="font-mono font-semibold tabular-nums">
                                            {formatCLP(asset.currentValue)}
                                        </span>
                                    </div>
                                    <div className="space-y-1">
                                        <Progress value={remainingRatio} aria-label="Valor residual" />
                                        <p className="text-xs text-muted-foreground text-right">
                                            {Math.round(remainingRatio)}% del valor original
                                        </p>
                                    </div>
                                </CardContent>
                            </Card>
                        );
                    })}
                </div>
            )}

            <RegisterAssetDialog open={registering} onClose={() => setRegistering(false)} />
        </div>
    );
}
