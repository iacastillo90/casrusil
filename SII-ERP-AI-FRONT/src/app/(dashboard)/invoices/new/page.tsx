"use client";

import { Suspense } from "react";
import { useSearchParams } from "next/navigation";
import { InvoiceForm } from "@/features/invoicing/components/InvoiceForm";
import { useInvoiceDraft } from "@/features/invoicing/hooks/useInvoiceDrafts";

function NewInvoice() {
    const draftId = useSearchParams().get("draftId");
    const { data: draft, isLoading, error } = useInvoiceDraft(draftId);

    if (draftId && isLoading) {
        return <p className="text-sm text-muted-foreground">Cargando borrador...</p>;
    }
    if (draftId && (error || !draft)) {
        return <p className="text-sm text-destructive">No se encontró el borrador.</p>;
    }
    if (draft && draft.status !== "DRAFT") {
        return <p className="text-sm text-muted-foreground">Este borrador ya fue emitido o descartado.</p>;
    }
    return <InvoiceForm key={draft?.id ?? "new"} draft={draft} />;
}

export default function NewInvoicePage() {
    return (
        <div className="space-y-6 max-w-4xl mx-auto">
            <div className="flex items-center justify-between">
                <h1 className="text-3xl font-bold tracking-tight">Nueva factura</h1>
            </div>
            <Suspense fallback={null}>
                <NewInvoice />
            </Suspense>
        </div>
    );
}
