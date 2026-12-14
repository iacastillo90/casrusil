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
import { formatCLP } from '@/lib/formatters';
import { useRegisterFixedAsset } from '@/features/accounting/hooks/useAccounting';

/**
 * Categorías del alta. El backend deprecia linealmente: 84 meses los vehículos
 * (VEHICLE) y 120 meses todo lo demás; la etiqueta lo dice para no prometer otra
 * vida útil.
 */
export const ASSET_CATEGORIES: { value: string; label: string }[] = [
    { value: 'VEHICLE', label: 'Vehículo' },
    { value: 'MACHINERY', label: 'Maquinaria y equipos' },
    { value: 'IT', label: 'Equipos computacionales' },
    { value: 'FURNITURE', label: 'Muebles y útiles' },
    { value: 'BUILDING', label: 'Construcciones e instalaciones' },
    { value: 'OTHER', label: 'Otro' },
];

export const assetCategoryLabel = (category: string) =>
    ASSET_CATEGORIES.find((option) => option.value === category)?.label ?? category;

const lifeMonths = (category: string) => (category === 'VEHICLE' ? 84 : 120);

const selectClass =
    'flex h-10 w-full rounded-md border border-input bg-background px-3 py-2 text-sm ring-offset-background focus:outline-none focus:ring-2 focus:ring-ring focus:ring-offset-2';

const todayIso = () => {
    const now = new Date();
    return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`;
};

interface RegisterAssetDialogProps {
    open: boolean;
    onClose: () => void;
}

type Field = 'name' | 'purchaseValue' | 'purchaseDate';

/** Alta de un activo fijo (`POST /fixed-assets`). */
export function RegisterAssetDialog({ open, onClose }: RegisterAssetDialogProps) {
    const mutation = useRegisterFixedAsset();
    const [name, setName] = useState('');
    const [category, setCategory] = useState('MACHINERY');
    const [purchaseValue, setPurchaseValue] = useState('');
    const [purchaseDate, setPurchaseDate] = useState(todayIso());
    const [errors, setErrors] = useState<Partial<Record<Field, string>>>({});

    const reset = mutation.reset;
    useEffect(() => {
        if (!open) return;
        setName('');
        setCategory('MACHINERY');
        setPurchaseValue('');
        setPurchaseDate(todayIso());
        setErrors({});
        reset();
    }, [open, reset]);

    const value = Number(purchaseValue);
    const monthly = Number.isFinite(value) && value > 0 ? Math.round(value / lifeMonths(category)) : null;

    const submit = async (event: FormEvent) => {
        event.preventDefault();
        const found: Partial<Record<Field, string>> = {};
        if (!name.trim()) found.name = 'El nombre del activo es obligatorio.';
        if (!purchaseValue.trim() || !Number.isFinite(value) || value <= 0) {
            found.purchaseValue = 'El valor de compra debe ser mayor que cero.';
        }
        if (!purchaseDate) found.purchaseDate = 'La fecha de compra es obligatoria.';
        setErrors(found);
        if (Object.keys(found).length > 0) return;
        try {
            await mutation.mutateAsync({ name: name.trim(), category, purchaseValue: value, purchaseDate });
            toast.success(`Activo ${name.trim()} registrado`);
            onClose();
        } catch {
            // Se muestra en el formulario.
        }
    };

    return (
        <Dialog open={open} onOpenChange={(next) => !next && onClose()}>
            <DialogContent>
                <DialogHeader>
                    <DialogTitle>Nuevo activo fijo</DialogTitle>
                    <DialogDescription>
                        Se registra con su valor de compra; la depreciación mensual se aplica con
                        «Ejecutar depreciación mensual».
                    </DialogDescription>
                </DialogHeader>
                <form className="space-y-4" onSubmit={submit} noValidate aria-label="Alta de activo fijo">
                    <div className="space-y-2">
                        <Label htmlFor="activo-nombre">Nombre</Label>
                        <Input
                            id="activo-nombre"
                            value={name}
                            onChange={(e) => setName(e.target.value)}
                            error={errors.name}
                            placeholder="Ej.: Camioneta de reparto"
                        />
                    </div>
                    <div className="space-y-2">
                        <Label htmlFor="activo-categoria">Categoría</Label>
                        <select
                            id="activo-categoria"
                            className={selectClass}
                            value={category}
                            onChange={(e) => setCategory(e.target.value)}
                        >
                            {ASSET_CATEGORIES.map((option) => (
                                <option key={option.value} value={option.value}>
                                    {option.label}
                                </option>
                            ))}
                        </select>
                        <p className="text-xs text-muted-foreground">
                            Vida útil que aplica el sistema: {lifeMonths(category)} meses, depreciación lineal.
                        </p>
                    </div>
                    <div className="grid gap-4 sm:grid-cols-2">
                        <div className="space-y-2">
                            <Label htmlFor="activo-valor">Valor de compra (CLP, neto)</Label>
                            <Input
                                id="activo-valor"
                                type="number"
                                inputMode="numeric"
                                min={1}
                                step={1}
                                value={purchaseValue}
                                onChange={(e) => setPurchaseValue(e.target.value)}
                                error={errors.purchaseValue}
                                helpText={monthly ? `Depreciación mensual: ${formatCLP(monthly)}` : undefined}
                            />
                        </div>
                        <div className="space-y-2">
                            <Label htmlFor="activo-fecha">Fecha de compra</Label>
                            <Input
                                id="activo-fecha"
                                type="date"
                                value={purchaseDate}
                                onChange={(e) => setPurchaseDate(e.target.value)}
                                error={errors.purchaseDate}
                            />
                        </div>
                    </div>
                    <p className="text-xs text-muted-foreground">
                        El alta no genera asiento contable: registra la compra con su factura o con un asiento manual.
                    </p>

                    {mutation.error && (
                        <Alert variant="destructive" role="alert" data-testid="activo-error">
                            <AlertTitle>No se registró el activo</AlertTitle>
                            <AlertDescription>{apiErrorMessage(mutation.error)}</AlertDescription>
                        </Alert>
                    )}

                    <DialogFooter>
                        <Button type="button" variant="outline" onClick={onClose}>
                            Cancelar
                        </Button>
                        <Button type="submit" disabled={mutation.isPending}>
                            {mutation.isPending && <Loader2 aria-hidden="true" className="mr-2 h-4 w-4 animate-spin" />}
                            Registrar activo
                        </Button>
                    </DialogFooter>
                </form>
            </DialogContent>
        </Dialog>
    );
}
