'use client';

import { useEffect, useState, type FormEvent } from 'react';
import { Save } from 'lucide-react';
import { toast } from 'sonner';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { ErrorState, TableSkeleton } from '@/features/accounting/components/DataStates';
import {
    TAX_REGIME_LABELS,
    formatPpmPercent,
    parsePpmPercent,
    useSaveTaxProfile,
    useTaxProfile,
    type TaxRegime,
} from '@/features/accounting/hooks/useTaxProfile';

const REGIMES = Object.keys(TAX_REGIME_LABELS) as TaxRegime[];

/**
 * Crea o edita el perfil tributario de la empresa (régimen y tasa PPM) con
 * `GET/PUT /annual-close/tax-profile`. El F22 y el PPM del F29 lo usan.
 */
export function TaxProfileForm() {
    const profile = useTaxProfile();
    const save = useSaveTaxProfile();

    const [regime, setRegime] = useState<TaxRegime | ''>('');
    const [ppm, setPpm] = useState('');
    const [ppmError, setPpmError] = useState<string | null>(null);

    useEffect(() => {
        if (profile.data) {
            setRegime(profile.data.regime);
            setPpm(formatPpmPercent(profile.data.ppmRate));
        }
    }, [profile.data]);

    if (profile.isLoading) {
        return <TableSkeleton rows={2} cols={2} />;
    }

    if (profile.error) {
        return (
            <ErrorState
                title="No se pudo cargar el perfil tributario"
                message={profile.error instanceof Error ? profile.error.message : 'Error desconocido'}
                onRetry={() => profile.refetch()}
                retrying={profile.isFetching}
            />
        );
    }

    const exists = Boolean(profile.data);

    const onSubmit = (event: FormEvent) => {
        event.preventDefault();
        if (!regime) {
            setPpmError(null);
            toast.error('Elige el régimen tributario');
            return;
        }
        const rate = parsePpmPercent(ppm);
        if (rate === null) {
            setPpmError('Escribe la tasa como porcentaje, por ejemplo 0,25 (entre 0 y 100).');
            return;
        }
        setPpmError(null);
        save.mutate(
            { regime, ppmRate: rate },
            {
                onSuccess: () => toast.success('Perfil tributario guardado'),
                onError: (error) =>
                    toast.error('No se pudo guardar el perfil tributario', {
                        description: error instanceof Error ? error.message : undefined,
                    }),
            },
        );
    };

    return (
        <Card>
            <CardHeader className="pb-2">
                <CardTitle className="text-base font-semibold">
                    {exists ? 'Perfil tributario de la empresa' : 'Crear el perfil tributario'}
                </CardTitle>
                {!exists ? (
                    <p className="text-sm text-muted-foreground" data-testid="tax-profile-missing">
                        La empresa todavía no tiene perfil tributario. Sin él no se puede calcular el
                        F22 ni el PPM.
                    </p>
                ) : null}
            </CardHeader>
            <CardContent>
                <form onSubmit={onSubmit} className="grid max-w-xl gap-4">
                    <div className="grid gap-2">
                        <Label htmlFor="tax-regime">Régimen tributario</Label>
                        <select
                            id="tax-regime"
                            className="flex h-10 w-full rounded-md border border-input bg-background px-3 py-2 text-sm ring-offset-background focus:outline-none focus:ring-2 focus:ring-ring focus:ring-offset-2"
                            value={regime}
                            onChange={(event) => setRegime(event.target.value as TaxRegime | '')}
                        >
                            <option value="">Elige un régimen…</option>
                            {REGIMES.map((value) => (
                                <option key={value} value={value}>
                                    {TAX_REGIME_LABELS[value]}
                                </option>
                            ))}
                        </select>
                    </div>
                    <div className="grid gap-2">
                        <Label htmlFor="tax-ppm">Tasa de PPM (%)</Label>
                        <Input
                            id="tax-ppm"
                            inputMode="decimal"
                            placeholder="0,25"
                            value={ppm}
                            onChange={(event) => setPpm(event.target.value)}
                            aria-invalid={ppmError ? true : undefined}
                            aria-describedby="tax-ppm-help"
                        />
                        <p id="tax-ppm-help" className="text-xs text-muted-foreground">
                            {ppmError ?? 'Porcentaje sobre las ventas netas del mes. Ejemplo: 0,25 para Pro Pyme. Déjalo vacío si no paga PPM.'}
                        </p>
                    </div>
                    <div>
                        <Button type="submit" loading={save.isPending}>
                            {!save.isPending && <Save aria-hidden="true" className="mr-2 h-4 w-4" />}
                            {exists ? 'Guardar cambios' : 'Crear perfil'}
                        </Button>
                    </div>
                </form>
            </CardContent>
        </Card>
    );
}

export default TaxProfileForm;
