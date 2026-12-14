"use client";

import { Suspense } from "react";
import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useQuery } from "@tanstack/react-query";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { ErrorState } from "@/features/accounting/components/DataStates";
import { InvoiceForm } from "@/features/invoicing/components/InvoiceForm";
import { invoiceService } from "@/features/invoicing/services/invoice.service";
import { apiErrorMessage } from "@/lib/api-errors";

/** D12: `/invoices/new?draft=<id>` abre el borrador de una cotización en "Revisar y emitir". */
function NewInvoiceContent() {
    const draftId = useSearchParams().get("draft");
    const draftQuery = useQuery({
        queryKey: ["invoice-drafts", draftId],
        queryFn: () => invoiceService.getDraft(draftId as string),
        enabled: Boolean(draftId),
        retry: false,
    });

    if (!draftId) {
        return <InvoiceForm />;
    }
    if (draftQuery.isLoading) {
        return <Skeleton className="h-64 w-full" />;
    }
    if (draftQuery.isError || !draftQuery.data) {
        return (
            <ErrorState
                title="No se pudo abrir el borrador"
                message={apiErrorMessage(draftQuery.error, "El borrador no existe o no es de esta empresa.")}
                onRetry={() => draftQuery.refetch()}
                retrying={draftQuery.isFetching}
            />
        );
    }
    if (draftQuery.data.status !== "PENDIENTE") {
        return (
            <div className="rounded-lg border p-6 text-sm">
                <p className="font-medium">
                    {draftQuery.data.status === "EMITIDO"
                        ? "Este borrador ya se emitió."
                        : "Este borrador se descartó."}
                </p>
                <div className="mt-4 flex gap-2">
                    {draftQuery.data.invoiceId && (
                        <Button asChild size="sm">
                            <Link href={`/invoices/${draftQuery.data.invoiceId}`}>Ver documento</Link>
                        </Button>
                    )}
                    <Button asChild size="sm" variant="outline">
                        <Link href="/invoices">Volver a Facturación</Link>
                    </Button>
                </div>
            </div>
        );
    }
    return <InvoiceForm draft={draftQuery.data} />;
}

export default function NewInvoicePage() {
    return (
        <div className="space-y-6 max-w-4xl mx-auto">
            <div className="flex items-center justify-between">
                <h1 className="text-3xl font-bold tracking-tight">Nueva Factura</h1>
            </div>

            <Suspense fallback={<Skeleton className="h-64 w-full" />}>
                <NewInvoiceContent />
            </Suspense>
        </div>
    );
}
