"use client";

import React, { useEffect, useState } from "react";
import { indicatorsService, EconomicIndicators } from "@/features/integration/services/indicators.service";
import { TrendingUp, DollarSign, Coins, AlertCircle, History } from "lucide-react";
import { Tooltip, TooltipContent, TooltipProvider, TooltipTrigger } from "@/components/ui/tooltip";
import { Skeleton } from "@/components/ui/skeleton";
import { Badge } from "@/components/ui/badge";

const formatCurrency = (value: number) =>
    new Intl.NumberFormat("es-CL", { style: "currency", currency: "CLP" }).format(value);

/** "2026-12-05" → "05-12-2026" sin pasar por Date (evita el corrimiento de zona). */
const formatDate = (iso?: string | null) => {
    if (!iso) return null;
    const [year, month, day] = iso.slice(0, 10).split("-");
    return year && month && day ? `${day}-${month}-${year}` : iso;
};

const show = (value: number | null | undefined) => (value == null ? "s/d" : formatCurrency(value));

/**
 * Indicadores del encabezado. Con B24 el backend entrega el último valor
 * guardado con su fecha, o nada: el widget dice cuál de los dos casos es y
 * nunca presenta un valor viejo como "de hoy".
 */
export function EconomicIndicatorsWidget() {
    const [indicators, setIndicators] = useState<EconomicIndicators | null>(null);
    const [loading, setLoading] = useState(true);
    const [error, setError] = useState(false);

    useEffect(() => {
        indicatorsService
            .getTodayIndicators()
            .then(setIndicators)
            .catch(() => setError(true))
            .finally(() => setLoading(false));
    }, []);

    if (loading) {
        return (
            <div className="flex items-center gap-2">
                <Skeleton className="h-6 w-20 rounded-full" />
                <Skeleton className="h-6 w-20 rounded-full" />
            </div>
        );
    }

    const unavailable =
        error ||
        !indicators ||
        indicators.status === "NO_DISPONIBLE" ||
        (indicators.uf == null && indicators.usd == null && indicators.utm == null);

    if (unavailable) {
        return (
            <TooltipProvider>
                <Tooltip>
                    <TooltipTrigger>
                        <Badge
                            variant="outline"
                            className="text-muted-foreground border-dashed"
                            data-testid="indicators-unavailable"
                        >
                            <AlertCircle className="w-3 h-3 mr-1" /> Indicadores no disponibles
                        </Badge>
                    </TooltipTrigger>
                    <TooltipContent>
                        <p>{indicators?.message ?? "No se pudieron obtener la UF, el dólar ni la UTM."}</p>
                    </TooltipContent>
                </Tooltip>
            </TooltipProvider>
        );
    }

    const stale = indicators.status === "ULTIMO_CONOCIDO";
    const date = formatDate(indicators.date);

    return (
        <TooltipProvider>
            <Tooltip>
                <TooltipTrigger asChild>
                    <div
                        className="flex items-center gap-2 bg-muted/50 p-1 px-3 rounded-full border border-border/50 text-xs font-medium backdrop-blur-sm hover:bg-muted/80 transition-colors cursor-help"
                        data-testid="indicators"
                    >
                        <div className="flex items-center gap-1 text-sky-600 dark:text-sky-400">
                            <TrendingUp className="w-3 h-3" />
                            <span>UF: {show(indicators.uf)}</span>
                        </div>
                        <div className="w-[1px] h-3 bg-border" />
                        <div className="flex items-center gap-1 text-emerald-600 dark:text-emerald-400">
                            <DollarSign className="w-3 h-3" />
                            <span>USD: {show(indicators.usd)}</span>
                        </div>
                        <div className="w-[1px] h-3 bg-border" />
                        <div className="flex items-center gap-1 text-amber-600 dark:text-amber-400">
                            <Coins className="w-3 h-3" />
                            <span>UTM: {show(indicators.utm)}</span>
                        </div>
                        {stale ? (
                            <>
                                <div className="w-[1px] h-3 bg-border" />
                                <span className="flex items-center gap-1 text-muted-foreground" data-testid="indicators-stale">
                                    <History className="w-3 h-3" />
                                    {date ? `al ${date}` : "último conocido"}
                                </span>
                            </>
                        ) : null}
                    </div>
                </TooltipTrigger>
                <TooltipContent>
                    <p>
                        {stale
                            ? indicators.message ?? `Último valor conocido${date ? ` (${date})` : ""}.`
                            : `Fuente: ${indicators.source ?? "mindicador.cl"}${date ? ` · valores del ${date}` : ""}`}
                    </p>
                </TooltipContent>
            </Tooltip>
        </TooltipProvider>
    );
}
