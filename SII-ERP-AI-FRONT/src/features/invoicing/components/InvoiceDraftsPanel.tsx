"use client";

import { useState } from "react";
import { toast } from "sonner";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { FileCheck2, Pencil, Plus, Trash2, X } from "lucide-react";
import Link from "next/link";
import { useDiscardInvoiceDraft, useInvoiceDrafts, useUpdateInvoiceDraft } from "../hooks/useInvoiceDrafts";
import { draftTotals, InvoiceDraft, InvoiceDraftLine } from "../services/invoiceDraft.service";

const clp = (n: number) => `$${Math.round(n).toLocaleString("es-CL")}`;

function DraftEditor({ draft, onClose }: { draft: InvoiceDraft; onClose: () => void }) {
    const update = useUpdateInvoiceDraft();
    const [receiverRut, setReceiverRut] = useState(draft.receiverRut ?? "");
    const [receiverName, setReceiverName] = useState(draft.receiverName ?? "");
    const [lines, setLines] = useState<InvoiceDraftLine[]>(draft.lines.map((l) => ({ ...l })));
    const totals = draftTotals(lines);

    const setLine = (i: number, patch: Partial<InvoiceDraftLine>) =>
        setLines((prev) => prev.map((l, idx) => (idx === i ? { ...l, ...patch } : l)));

    const save = () => {
        update.mutate(
            { id: draft.id, body: { receiverRut, receiverName, lines } },
            {
                onSuccess: () => {
                    toast.success("Borrador guardado");
                    onClose();
                },
                onError: (e: unknown) => toast.error(e instanceof Error ? e.message : "No se pudo guardar el borrador"),
            },
        );
    };

    return (
        <div className="space-y-3 rounded-md border p-4">
            <div className="grid gap-2 md:grid-cols-2">
                <Input aria-label="RUT receptor" value={receiverRut} onChange={(e) => setReceiverRut(e.target.value)} />
                <Input aria-label="Razón social receptor" value={receiverName} onChange={(e) => setReceiverName(e.target.value)} />
            </div>
            {lines.map((line, i) => (
                <div key={i} className="grid grid-cols-[1fr_90px_120px_auto] gap-2">
                    <Input aria-label="Descripción" value={line.description} onChange={(e) => setLine(i, { description: e.target.value })} />
                    <Input aria-label="Cantidad" type="number" min="0" step="any" value={line.quantity}
                        onChange={(e) => setLine(i, { quantity: Number(e.target.value) })} />
                    <Input aria-label="Precio neto" type="number" min="0" step="any" value={line.unitPrice}
                        onChange={(e) => setLine(i, { unitPrice: Number(e.target.value) })} />
                    <Button variant="ghost" size="icon" aria-label="Quitar línea" disabled={lines.length === 1}
                        onClick={() => setLines((prev) => prev.filter((_, idx) => idx !== i))}>
                        <X className="h-4 w-4" />
                    </Button>
                </div>
            ))}
            <Button variant="outline" size="sm"
                onClick={() => setLines((prev) => [...prev, { description: "", quantity: 1, unitPrice: 0 }])}>
                <Plus className="mr-1 h-3 w-3" /> Agregar línea
            </Button>
            <div className="text-sm text-right">
                Neto {clp(totals.net)} · IVA {clp(totals.tax)} · <strong>Total {clp(totals.total)}</strong>
            </div>
            <div className="flex justify-end gap-2">
                <Button variant="ghost" onClick={onClose}>Cancelar</Button>
                <Button onClick={save} disabled={update.isPending}>Guardar borrador</Button>
            </div>
        </div>
    );
}

/**
 * Borradores de factura creados al aceptar cotizaciones. Se revisan y editan aquí; "Emitir" abre
 * el formulario de factura precargado, y al emitir el borrador queda cerrado.
 */
export function InvoiceDraftsPanel() {
    const { data: drafts, isLoading } = useInvoiceDrafts();
    const discard = useDiscardInvoiceDraft();
    const [editing, setEditing] = useState<string | null>(null);
    const pending = (drafts ?? []).filter((d) => d.status === "DRAFT");

    return (
        <Card>
            <CardHeader>
                <CardTitle>Borradores de factura</CardTitle>
                <CardDescription>
                    Se preparan al aceptar una cotización. Revísalos antes de emitir: nunca se emiten solos.
                </CardDescription>
            </CardHeader>
            <CardContent className="space-y-3">
                {isLoading && <p className="text-sm text-muted-foreground">Cargando borradores...</p>}
                {!isLoading && pending.length === 0 && (
                    <p className="text-sm text-muted-foreground">No hay borradores pendientes.</p>
                )}
                {pending.map((draft) => (
                    <div key={draft.id} className="space-y-2 border-b pb-3">
                        <div className="flex items-center justify-between gap-2">
                            <div>
                                <div className="font-medium">{draft.receiverName}</div>
                                <div className="text-xs text-muted-foreground">
                                    {draft.receiverRut} · {draft.lines.length} línea(s)
                                </div>
                            </div>
                            <div className="flex items-center gap-2">
                                <span className="font-medium">{clp(draft.totalAmount)}</span>
                                <Button variant="outline" size="sm" onClick={() => setEditing(draft.id)}>
                                    <Pencil className="mr-1 h-3 w-3" /> Revisar
                                </Button>
                                <Button asChild size="sm">
                                    <Link href={`/invoices/new?draftId=${draft.id}`}>
                                        <FileCheck2 className="mr-1 h-3 w-3" /> Emitir
                                    </Link>
                                </Button>
                                <Button variant="ghost" size="sm" disabled={discard.isPending}
                                    onClick={() => discard.mutate(draft.id, {
                                        onSuccess: () => toast.success("Borrador descartado"),
                                    })}>
                                    <Trash2 className="mr-1 h-3 w-3" /> Descartar
                                </Button>
                            </div>
                        </div>
                        {editing === draft.id && <DraftEditor draft={draft} onClose={() => setEditing(null)} />}
                    </div>
                ))}
            </CardContent>
        </Card>
    );
}
