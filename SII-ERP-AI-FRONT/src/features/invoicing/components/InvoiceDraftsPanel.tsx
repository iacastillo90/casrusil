"use client";

import Link from "next/link";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { FileClock } from "lucide-react";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { usePendingInvoiceDrafts } from "@/features/invoicing/hooks/useInvoices";
import { invoiceService } from "@/features/invoicing/services/invoice.service";
import { apiErrorMessage } from "@/lib/api-errors";
import { formatCLP, formatDate, formatRut } from "@/lib/formatters";

const TIPO: Record<number, string> = { 33: "Factura (33)", 34: "Factura exenta (34)" };

/**
 * D12: borradores de factura creados al aceptar una cotización. No están emitidos:
 * "Revisar y emitir" abre el formulario de emisión con el borrador cargado.
 * Si no hay borradores pendientes no se muestra nada.
 */
export function InvoiceDraftsPanel() {
    const { data: drafts } = usePendingInvoiceDrafts();
    const queryClient = useQueryClient();
    const discard = useMutation({
        mutationFn: (id: string) => invoiceService.discardDraft(id),
        onSuccess: () => {
            toast.success("Borrador descartado");
            void queryClient.invalidateQueries({ queryKey: ["invoice-drafts"] });
        },
        onError: (error) => toast.error("No se pudo descartar el borrador", { description: apiErrorMessage(error) }),
    });

    if (!drafts || drafts.length === 0) return null;

    return (
        <Card data-testid="invoice-drafts">
            <CardHeader>
                <CardTitle className="flex items-center gap-2 text-base">
                    <FileClock aria-hidden="true" className="h-4 w-4" />
                    Borradores por emitir
                </CardTitle>
                <CardDescription>
                    Creados al aceptar cotizaciones, con sus precios netos. No tienen folio ni van al SII hasta que
                    los emitas.
                </CardDescription>
            </CardHeader>
            <CardContent className="p-0">
                <div className="overflow-x-auto">
                    <Table>
                        <TableHeader>
                            <TableRow>
                                <TableHead>Cliente</TableHead>
                                <TableHead>Tipo</TableHead>
                                <TableHead>Creado</TableHead>
                                <TableHead className="text-right">Total</TableHead>
                                <TableHead className="text-right">Acciones</TableHead>
                            </TableRow>
                        </TableHeader>
                        <TableBody>
                            {drafts.map((draft) => (
                                <TableRow key={draft.id} data-testid={`draft-${draft.quoteId}`}>
                                    <TableCell>
                                        <div className="font-medium">{draft.receiverName ?? "—"}</div>
                                        <div className="font-mono text-xs text-muted-foreground">
                                            {formatRut(draft.receiverRut)}
                                        </div>
                                    </TableCell>
                                    <TableCell>{TIPO[draft.tipoDte] ?? draft.tipoDte}</TableCell>
                                    <TableCell>{formatDate(draft.createdAt)}</TableCell>
                                    <TableCell className="text-right font-mono tabular-nums">
                                        {formatCLP(draft.totalAmount)}
                                    </TableCell>
                                    <TableCell className="text-right">
                                        <div className="flex justify-end gap-2">
                                            <Button asChild size="sm">
                                                <Link href={`/invoices/new?draft=${draft.id}`}>Revisar y emitir</Link>
                                            </Button>
                                            <Button
                                                size="sm"
                                                variant="outline"
                                                onClick={() => discard.mutate(draft.id)}
                                                loading={discard.isPending && discard.variables === draft.id}
                                            >
                                                Descartar
                                            </Button>
                                        </div>
                                    </TableCell>
                                </TableRow>
                            ))}
                        </TableBody>
                    </Table>
                </div>
            </CardContent>
        </Card>
    );
}
