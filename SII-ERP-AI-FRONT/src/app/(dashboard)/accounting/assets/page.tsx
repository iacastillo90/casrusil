"use client";

import { useState } from "react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import {
    useFixedAssets,
    useRegisterAsset,
    useRunDepreciation,
    useUsefulLifeTable,
} from "@/features/fixed_assets/hooks/useFixedAssets";
import { Calculator, Monitor, Truck, Cog, Plus } from "lucide-react";
import { formatCLP } from "@/lib/formatters";
import { getErrorMessage } from "@/types/api-error.types";
import { toast } from "sonner";

const CATEGORY_LABELS: Record<string, string> = {
    VEHICLE: "Vehículo",
    IT: "Equipo computacional",
    FURNITURE: "Muebles y enseres",
    MACHINERY: "Maquinaria y equipos",
    INSTALLATIONS: "Instalaciones",
    TOOLS: "Herramientas",
};

const currentMonth = () => {
    const d = new Date();
    return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}`;
};

const METHOD_LABELS: Record<string, string> = {
    NORMAL: "Normal",
    ACELERADA: "Acelerada",
    INSTANTANEA: "Instantánea",
};

function RegisterAssetForm({ onDone }: { onDone: () => void }) {
    const { data: lifeTable } = useUsefulLifeTable();
    const register = useRegisterAsset();
    const [name, setName] = useState("");
    const [category, setCategory] = useState("IT");
    const [value, setValue] = useState("");
    const [date, setDate] = useState("");
    const [method, setMethod] = useState<"NORMAL" | "ACELERADA" | "INSTANTANEA">("NORMAL");
    const [life, setLife] = useState("");

    const defaultLife = lifeTable?.[category];

    const submit = (e: React.FormEvent) => {
        e.preventDefault();
        register.mutate(
            {
                name,
                category,
                purchaseValue: Number(value),
                purchaseDate: date,
                depreciationMethod: method,
                usefulLifeMonths: life ? Number(life) : undefined,
            },
            {
                onSuccess: () => {
                    toast.success("Activo registrado.");
                    onDone();
                },
                onError: (err) => toast.error(getErrorMessage(err)),
            }
        );
    };

    return (
        <Card>
            <CardHeader>
                <CardTitle className="text-lg">Registrar activo fijo</CardTitle>
            </CardHeader>
            <CardContent>
                <form onSubmit={submit} className="grid gap-4 md:grid-cols-3">
                    <div className="space-y-1">
                        <Label htmlFor="asset-name">Nombre</Label>
                        <Input id="asset-name" value={name} onChange={(e) => setName(e.target.value)} required />
                    </div>
                    <div className="space-y-1">
                        <Label>Tipo de bien</Label>
                        <Select value={category} onValueChange={setCategory}>
                            <SelectTrigger><SelectValue /></SelectTrigger>
                            <SelectContent>
                                {Object.entries(CATEGORY_LABELS).map(([key, label]) => (
                                    <SelectItem key={key} value={key}>{label}</SelectItem>
                                ))}
                            </SelectContent>
                        </Select>
                    </div>
                    <div className="space-y-1">
                        <Label htmlFor="asset-value">Valor de compra (neto)</Label>
                        <Input id="asset-value" type="number" min={2} value={value} onChange={(e) => setValue(e.target.value)} required />
                    </div>
                    <div className="space-y-1">
                        <Label htmlFor="asset-date">Fecha de compra</Label>
                        <Input id="asset-date" type="date" value={date} onChange={(e) => setDate(e.target.value)} required />
                    </div>
                    <div className="space-y-1">
                        <Label>Método</Label>
                        <Select value={method} onValueChange={(v) => setMethod(v as "NORMAL" | "ACELERADA" | "INSTANTANEA")}>
                            <SelectTrigger><SelectValue /></SelectTrigger>
                            <SelectContent>
                                <SelectItem value="NORMAL">Normal</SelectItem>
                                <SelectItem value="ACELERADA">Acelerada (un tercio de la vida útil)</SelectItem>
                                <SelectItem value="INSTANTANEA">Instantánea Pro Pyme (todo menos $1 en el mes de compra)</SelectItem>
                            </SelectContent>
                        </Select>
                    </div>
                    <div className="space-y-1">
                        <Label htmlFor="asset-life">Vida útil normal (meses)</Label>
                        <Input
                            id="asset-life"
                            type="number"
                            min={12}
                            placeholder={defaultLife ? `${defaultLife} según tabla del SII` : "120"}
                            value={life}
                            onChange={(e) => setLife(e.target.value)}
                        />
                    </div>
                    <div className="md:col-span-3 flex gap-2 justify-end">
                        <Button type="button" variant="ghost" onClick={onDone}>Cancelar</Button>
                        <Button type="submit" disabled={register.isPending}>Registrar</Button>
                    </div>
                </form>
            </CardContent>
        </Card>
    );
}

export default function FixedAssetsPage() {
    const { data: assets, isLoading } = useFixedAssets();
    const runDepreciation = useRunDepreciation();
    const [period, setPeriod] = useState(currentMonth);
    const [showForm, setShowForm] = useState(false);

    const handleRunDepreciation = () => {
        runDepreciation.mutate(period, {
            onSuccess: (result) =>
                toast.success(
                    result.entryCreated
                        ? `Depreciación de ${result.period}: ${formatCLP(result.totalAmount)} en ${result.assets} activo(s), con su asiento contable.`
                        : `No había montos por depreciar en ${result.period}.`
                ),
            onError: (err) => toast.error(getErrorMessage(err)),
        });
    };

    const getIcon = (category: string) => {
        switch (category) {
            case "VEHICLE": return <Truck className="h-5 w-5 text-blue-500" />;
            case "IT": return <Monitor className="h-5 w-5 text-purple-500" />;
            default: return <Cog className="h-5 w-5 text-gray-500" />;
        }
    };

    return (
        <div className="space-y-6">
            <div className="flex flex-wrap items-center justify-between gap-4">
                <div>
                    <h1 className="text-3xl font-bold tracking-tight">Activos Fijos y Depreciación</h1>
                    <p className="text-muted-foreground mt-1">
                        Depreciación lineal tributaria hasta $1, desde el mes siguiente a la compra.
                    </p>
                </div>
                <div className="flex items-center gap-2">
                    <Button variant="outline" onClick={() => setShowForm((v) => !v)}>
                        <Plus className="mr-2 h-4 w-4" /> Registrar activo
                    </Button>
                    <input
                        type="month"
                        aria-label="Mes a depreciar"
                        value={period}
                        onChange={(e) => e.target.value && setPeriod(e.target.value)}
                        className="border rounded px-2 py-1 text-sm"
                    />
                    <Button onClick={handleRunDepreciation} disabled={runDepreciation.isPending}>
                        <Calculator className="mr-2 h-4 w-4" /> Depreciar mes
                    </Button>
                </div>
            </div>

            {showForm && <RegisterAssetForm onDone={() => setShowForm(false)} />}

            <div className="grid gap-4 md:grid-cols-2 lg:grid-cols-3">
                {isLoading ? (
                    <p>Cargando activos...</p>
                ) : !assets || assets.length === 0 ? (
                    <p>No hay activos registrados.</p>
                ) : (
                    assets.map((asset) => {
                        const remainingPct = asset.purchaseValue > 0
                            ? Math.max(0, Math.min(100, (asset.currentResidualValue / asset.purchaseValue) * 100))
                            : 0;
                        return (
                            <Card key={asset.id} className="overflow-hidden">
                                <div className="bg-slate-50 border-b p-3 flex justify-between items-center">
                                    <div className="flex items-center gap-2">
                                        {getIcon(asset.category)}
                                        <span className="font-semibold text-sm">
                                            {CATEGORY_LABELS[asset.category] ?? asset.category}
                                        </span>
                                    </div>
                                    <Badge variant="outline">{asset.purchaseDate}</Badge>
                                </div>
                                <CardHeader className="pb-2">
                                    <CardTitle className="text-lg">{asset.name}</CardTitle>
                                </CardHeader>
                                <CardContent className="space-y-2 text-sm">
                                    <div className="flex justify-between">
                                        <span className="text-muted-foreground">Valor de compra</span>
                                        <span className="font-medium">{formatCLP(asset.purchaseValue)}</span>
                                    </div>
                                    <div className="flex justify-between">
                                        <span className="text-muted-foreground">Depreciación acumulada</span>
                                        <span>{formatCLP(asset.accumulatedDepreciation)}</span>
                                    </div>
                                    <div className="flex justify-between border-t pt-2">
                                        <span className="text-muted-foreground">Valor libro</span>
                                        <span className="font-bold text-primary">{formatCLP(asset.currentResidualValue)}</span>
                                    </div>
                                    <div className="flex justify-between text-xs text-muted-foreground">
                                        <span>
                                            {METHOD_LABELS[asset.depreciationMethod] ?? "Normal"} ·{" "}
                                            {asset.effectiveLifeMonths} meses · {formatCLP(asset.monthlyDepreciation)}/mes
                                        </span>
                                        <span>{asset.lastDepreciationPeriod ? `hasta ${asset.lastDepreciationPeriod}` : "sin depreciar"}</span>
                                    </div>
                                    <div className="w-full bg-gray-200 rounded-full h-2" aria-hidden>
                                        <div className="bg-primary h-2 rounded-full transition-all" style={{ width: `${remainingPct}%` }} />
                                    </div>
                                </CardContent>
                            </Card>
                        );
                    })
                )}
            </div>
        </div>
    );
}
