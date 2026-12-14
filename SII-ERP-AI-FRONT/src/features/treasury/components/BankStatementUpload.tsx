"use client";

import Link from "next/link";
import { APP_ROUTES } from "@/config/routes";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { RefreshCw, Info } from "lucide-react";
import { toast } from "sonner";
import { useSyncBankTransactions } from "@/features/banking/hooks/useBanking";

const getErrorMessage = (error: unknown): string =>
    error instanceof Error ? error.message : "Inténtalo nuevamente";

export function BankStatementUpload() {
    const syncTransactions = useSyncBankTransactions();

    const handleSync = () => {
        syncTransactions.mutate(undefined, {
            onSuccess: () => toast.success("Movimientos bancarios sincronizados."),
            onError: (error) =>
                toast.error("No se pudieron sincronizar los movimientos bancarios.", {
                    description: getErrorMessage(error),
                }),
        });
    };

    return (
        <Card>
            <CardHeader>
                <CardTitle className="flex items-center gap-2">
                    <RefreshCw className="h-5 w-5 text-indigo-600" />
                    Sincronización Bancaria
                </CardTitle>
                <CardDescription>
                    Sincroniza los movimientos de tus bancos conectados para conciliarlos.
                </CardDescription>
            </CardHeader>
            <CardContent className="space-y-4">
                <div className="flex items-start gap-2 rounded-lg border bg-muted/40 p-3 text-sm">
                    <Info aria-hidden="true" className="mt-0.5 h-4 w-4 shrink-0 text-muted-foreground" />
                    <p>
                        Para cargar una cartola en CSV usa{" "}
                        <Link
                            href={APP_ROUTES.PROTECTED.TREASURY.RECONCILIATION}
                            className="font-medium text-primary underline underline-offset-4"
                        >
                            Conciliación bancaria
                        </Link>
                        : importa los movimientos y te sugiere el asiento de cada uno.
                    </p>
                </div>

                <Button onClick={handleSync} disabled={syncTransactions.isPending}>
                    <RefreshCw className={`mr-2 h-4 w-4 ${syncTransactions.isPending ? "animate-spin" : ""}`} />
                    {syncTransactions.isPending ? "Sincronizando..." : "Sincronizar movimientos"}
                </Button>
            </CardContent>
        </Card>
    );
}
