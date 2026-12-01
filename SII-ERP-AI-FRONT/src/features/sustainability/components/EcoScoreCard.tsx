"use client";

import { useQuery } from "@tanstack/react-query";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Leaf } from "lucide-react";
import { sustainabilityService } from "../services/sustainability.service";

/**
 * Eco-Score del panel. Usa la misma fuente que /sustainability
 * (GET /sustainability/score): antes leía el score global del escudo
 * financiero (85 fijo, C5) y contradecía la pantalla de sostenibilidad. Sin
 * datos ambientales no se muestra puntaje (decisión del dueño).
 */
export const EcoScoreCard = () => {
    const { data, isLoading, isError } = useQuery({
        queryKey: ["green-passport"],
        queryFn: () => sustainabilityService.getGreenPassport(),
    });

    if (isLoading) {
        return (
            <Card>
                <CardHeader>
                    <CardTitle className="text-base font-semibold">Eco Score</CardTitle>
                </CardHeader>
                <CardContent>
                    <div className="h-16 w-full animate-pulse rounded bg-muted/20" />
                </CardContent>
            </Card>
        );
    }

    if (isError || !data || !data.hasEcoData) {
        return (
            <Card>
                <CardHeader>
                    <CardTitle className="text-base font-semibold">Eco Score</CardTitle>
                </CardHeader>
                <CardContent>
                    <p className="text-sm font-medium">
                        {isError ? "Sin evaluación de sostenibilidad disponible." : "Sin datos suficientes"}
                    </p>
                    {!isError ? (
                        <p className="text-xs text-muted-foreground mt-1">
                            Registra compras a proveedores verdes o tu huella de carbono para calcularlo.
                        </p>
                    ) : null}
                </CardContent>
            </Card>
        );
    }

    return (
        <Card>
            <CardHeader className="flex flex-row items-center justify-between pb-2">
                <CardTitle className="text-base font-semibold">Eco Score</CardTitle>
                <Leaf className="h-4 w-4 text-green-600" />
            </CardHeader>
            <CardContent>
                <div className="text-3xl font-bold" suppressHydrationWarning>{Math.round(data.ecoScore)}/100</div>
                <p className="text-sm text-muted-foreground mt-1">{data.scoreLevel}</p>
            </CardContent>
        </Card>
    );
};
