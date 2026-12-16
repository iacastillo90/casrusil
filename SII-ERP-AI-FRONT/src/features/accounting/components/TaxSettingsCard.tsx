"use client";

import { useEffect, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { accountingService, TaxRegime } from "../services/accounting.service";

const REGIMES: { value: TaxRegime; label: string }[] = [
    { value: "PRO_PYME_GENERAL", label: "Pro Pyme General (14 D N°3)" },
    { value: "PRO_PYME_TRANSPARENTE", label: "Pro Pyme Transparente (14 D N°8)" },
    { value: "GENERAL_14A", label: "Régimen general (14 A)" },
];

const formatRate = (rate: number) => `${rate.toLocaleString("es-CL", { maximumFractionDigits: 3 })} %`;

/**
 * Régimen tributario y tasa de PPM con que se calcula el F29. Si la tasa queda vacía se usa la
 * legal del régimen para cada mes; el contador la fija cuando los ingresos del año anterior
 * superan 50.000 UF o en el régimen general.
 */
export const TaxSettingsCard = () => {
    const queryClient = useQueryClient();
    const { data, isLoading, error } = useQuery({
        queryKey: ["tax-settings"],
        queryFn: accountingService.getTaxSettings,
    });
    const [regime, setRegime] = useState<TaxRegime>("PRO_PYME_GENERAL");
    const [rate, setRate] = useState("");

    useEffect(() => {
        if (data) {
            setRegime(data.regime);
            setRate(data.ppmRate == null ? "" : String(data.ppmRate));
        }
    }, [data]);

    const save = useMutation({
        mutationFn: () => accountingService.updateTaxSettings(regime, rate.trim() === "" ? null : Number(rate.replace(",", "."))),
        onSuccess: () => {
            toast.success("Configuración tributaria guardada.");
            queryClient.invalidateQueries({ queryKey: ["tax-settings"] });
            queryClient.invalidateQueries({ queryKey: ["f29-preview"] });
        },
        onError: () => toast.error("No se pudo guardar: revisa la tasa (entre 0 y 10 %)."),
    });

    if (isLoading) return <div className="animate-pulse h-32 bg-gray-100 rounded-lg" aria-label="Cargando régimen" />;
    if (error || !data) return null;

    return (
        <Card>
            <CardHeader>
                <CardTitle>Régimen tributario y PPM</CardTitle>
                <CardDescription>
                    {data.configured ? data.regimeLabel : `${data.regimeLabel}, por defecto hasta que el contador lo confirme`}
                    {" · "}PPM del mes: {formatRate(data.currentPpmRate)}
                    {data.legalPpmRate ? " (tasa legal)" : " (fijada por el contador)"}
                </CardDescription>
            </CardHeader>
            <CardContent>
                <form
                    className="grid gap-4 md:grid-cols-3 items-end"
                    onSubmit={(e) => {
                        e.preventDefault();
                        save.mutate();
                    }}
                >
                    <div className="space-y-1">
                        <Label>Régimen</Label>
                        <Select value={regime} onValueChange={(v) => setRegime(v as TaxRegime)}>
                            <SelectTrigger><SelectValue /></SelectTrigger>
                            <SelectContent>
                                {REGIMES.map((r) => (
                                    <SelectItem key={r.value} value={r.value}>{r.label}</SelectItem>
                                ))}
                            </SelectContent>
                        </Select>
                    </div>
                    <div className="space-y-1">
                        <Label htmlFor="ppm-rate">Tasa de PPM (%)</Label>
                        <Input
                            id="ppm-rate"
                            inputMode="decimal"
                            placeholder="Vacía: tasa legal"
                            value={rate}
                            onChange={(e) => setRate(e.target.value)}
                        />
                    </div>
                    <Button type="submit" disabled={save.isPending}>Guardar</Button>
                </form>
            </CardContent>
        </Card>
    );
};
