"use client";

import { httpStatusOf } from "@/lib/api";
import { useState } from "react";
import { useInvoice } from "@/features/invoicing/hooks/useInvoices";
import { useParams } from "next/navigation";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { formatCLP, formatDate, formatRut } from "@/lib/formatters";
import { dueDateSourceLabel } from "@/lib/status-labels";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import PDFDownloadButton from "@/components/ui/pdf-download-button";
import { ACTION_ROLES, hasRole } from "@/config/routes";
import { useAuthStore } from "@/features/auth/stores/auth.store";
import { InvoicePDF } from "@/features/invoicing/components/InvoicePDF";
import { DTEStatusTracker } from "@/features/invoicing/components/DTEStatusTracker";
import type { InvoiceLine } from "@/features/invoicing/types/invoice.types";
import { Button } from "@/components/ui/button";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { InvoiceStatusBadges } from "@/components/shared/StatusBadge";
import { AlertCircle, Calculator, Download, FileText, History, Send } from "lucide-react";
import { toast } from "sonner";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { AccountingEntryCard } from "@/features/accounting/components/AccountingEntryCard";
import { InvoiceAuditTrail } from "@/features/invoicing/components/InvoiceAuditTrail";
import { accountingService } from "@/features/accounting/services/accounting.service";
import { siiService } from "@/features/sii/services/sii.service";
import { useQuery, useQueryClient } from "@tanstack/react-query";

export default function InvoiceDetailPage() {
    const params = useParams();
    const id = params.id as string;
    const { data: invoice, isLoading, isError, error } = useInvoice(id);
    const queryClient = useQueryClient();
    const [isSendingToSii, setIsSendingToSii] = useState(false);
    const role = useAuthStore((state) => state.user?.role);

    // Fetch accounting entry for this invoice
    const { data: accountingEntry, isLoading: isLoadingEntry } = useQuery({
        queryKey: ['invoice-accounting-entry', id],
        queryFn: () => accountingService.getInvoiceAccountingEntry(id),
        enabled: !!id,
    });

    // Fetch audit trail for this invoice
    const { data: auditTrail, isLoading: isLoadingAudit } = useQuery({
        queryKey: ['invoice-audit-trail', id],
        queryFn: () => accountingService.getInvoiceAuditTrail(id),
        enabled: !!id,
    });

    if (isLoading) {
        return (
            <div className="flex items-center justify-center min-h-[400px]">
                <div className="text-center">
                    <div className="h-8 w-8 border-4 border-primary border-t-transparent rounded-full animate-spin mx-auto mb-4" />
                    <p className="text-muted-foreground">Cargando factura...</p>
                </div>
            </div>
        );
    }

    if (!invoice) {
        // 400/403/404: el documento no existe para esta empresa (una factura
        // de otra empresa responde 400). Solo un error sin código HTTP o un
        // 5xx es un problema de conexión o del servidor (F11).
        const status = httpStatusOf(error);
        const isRealError = isError && (status === undefined || status >= 500);
        return (
            <div className="flex items-center justify-center min-h-[400px]">
                <div className="text-center space-y-2">
                    {isRealError ? (
                        <AlertCircle className="h-16 w-16 text-destructive mx-auto mb-4 opacity-60" />
                    ) : (
                        <FileText className="h-16 w-16 text-muted-foreground mx-auto mb-4 opacity-50" />
                    )}
                    <h2 className="text-2xl font-bold">
                        {isRealError ? "No se pudo cargar la factura" : "Factura no encontrada"}
                    </h2>
                    <p className="text-muted-foreground">
                        {isRealError
                            ? status === undefined
                                ? "No hubo respuesta del servidor. Revisa tu conexión e inténtalo de nuevo."
                                : "El servidor no pudo consultar el documento. Inténtalo de nuevo en unos minutos."
                            : "La factura solicitada no existe en tu empresa."}
                    </p>
                </div>
            </div>
        );
    }

    // Solo se envía al SII lo que emitió este sistema (F18: un documento
    // importado del RCV ya está en el SII), que no se haya enviado, y solo si
    // el rol puede firmar y enviar DTE (POST /sii/dte/{id}/send: ADMIN y
    // ACCOUNTANT, F19).
    const alreadySent = ["SENT", "ACCEPTED", "ACCEPTED_WITH_OBJECTIONS", "REJECTED", "CANCELLED"].includes(
        (invoice.displayStatus ?? "").toUpperCase(),
    );
    const canSendToSii = Boolean(invoice.ownEmission) && !alreadySent && hasRole(role, ACTION_ROLES.SII);

    const handleSendToSii = async () => {
        setIsSendingToSii(true);
        try {
            const result = await siiService.sendDte(invoice.id);
            if (result.success) {
                toast.success("Documento enviado al SII", {
                    description: result.message ?? "El DTE quedó en estado enviado.",
                });
                await Promise.all([
                    queryClient.invalidateQueries({ queryKey: ["invoices", id] }),
                    queryClient.invalidateQueries({ queryKey: ["invoice-audit-trail", id] }),
                ]);
            } else {
                toast.error("El SII no aceptó el envío", {
                    description: result.message ?? "Revisa el certificado y el CAF antes de reintentar.",
                });
            }
        } catch (error: unknown) {
            const message =
                (error as { response?: { data?: { message?: string } } } | null)?.response?.data?.message ??
                (error instanceof Error ? error.message : "Inténtalo nuevamente");
            toast.error("No se pudo enviar al SII", { description: message });
        } finally {
            setIsSendingToSii(false);
        }
    };

    return (
        <div className="space-y-6 max-w-6xl mx-auto">
            {/* Header */}
            <div className="flex items-center justify-between">
                <div className="flex flex-col gap-2">
                    <div className="flex flex-wrap items-center gap-3">
                        <h1 className="text-3xl font-bold tracking-tight">Factura #{invoice.folio}</h1>
                        <InvoiceStatusBadges invoice={invoice} />
                    </div>
                    <p className="text-muted-foreground">Vista 360° con trazabilidad completa</p>
                </div>
                <div className="flex gap-2">
                    <PDFDownloadButton
                        getDocument={() => <InvoicePDF invoice={invoice} />}
                        fileName={`factura-${invoice.folio}.pdf`}
                        variant="outline"
                        icon={<Download className="mr-2 h-4 w-4" />}
                    >
                        Descargar PDF
                    </PDFDownloadButton>
                    {canSendToSii && (
                        <Button onClick={handleSendToSii} loading={isSendingToSii}>
                            {!isSendingToSii && <Send className="mr-2 h-4 w-4" />}
                            Enviar al SII
                        </Button>
                    )}
                </div>
            </div>

            {["ACCEPTED", "ACCEPTED_WITH_OBJECTIONS"].includes(invoice.displayStatus ?? "") && (
                <Alert>
                    <AlertCircle className="h-4 w-4" />
                    <AlertTitle>Documento aceptado por el SII</AlertTitle>
                    <AlertDescription>
                        El asiento contable se genera automáticamente y queda disponible en la pestaña
                        Contabilidad.
                    </AlertDescription>
                </Alert>
            )}

            <DTEStatusTracker invoiceId={id} status={invoice.displayStatus ?? "PENDING"} />

            {/* Tabbed Interface */}
            <Tabs defaultValue="general" className="w-full">
                <TabsList className="grid w-full grid-cols-3 lg:w-auto">
                    <TabsTrigger value="general" className="gap-2">
                        <FileText className="h-4 w-4" />
                        <span className="hidden sm:inline">General</span>
                    </TabsTrigger>
                    <TabsTrigger value="contabilidad" className="gap-2">
                        <Calculator className="h-4 w-4" />
                        <span className="hidden sm:inline">Contabilidad</span>
                    </TabsTrigger>
                    <TabsTrigger value="trazabilidad" className="gap-2">
                        <History className="h-4 w-4" />
                        <span className="hidden sm:inline">Trazabilidad</span>
                    </TabsTrigger>
                </TabsList>

                {/* General Tab */}
                <TabsContent value="general" className="space-y-6 mt-6">
                    <div className="grid gap-6 md:grid-cols-2">
                        <Card>
                            <CardHeader>
                                <CardTitle>Emisor</CardTitle>
                            </CardHeader>
                            <CardContent>
                                <dl className="grid grid-cols-3 gap-2 text-sm">
                                    <dt className="font-medium text-muted-foreground">Razón Social:</dt>
                                    <dd className="col-span-2">{invoice.issuerName || '—'}</dd>
                                    <dt className="font-medium text-muted-foreground">RUT:</dt>
                                    <dd className="col-span-2">{formatRut(invoice.issuerRut)}</dd>
                                </dl>
                            </CardContent>
                        </Card>
                        <Card>
                            <CardHeader>
                                <CardTitle>Receptor</CardTitle>
                            </CardHeader>
                            <CardContent>
                                <dl className="grid grid-cols-3 gap-2 text-sm">
                                    <dt className="font-medium text-muted-foreground">Razón Social:</dt>
                                    <dd className="col-span-2">
                                        {invoice.recipientName || (
                                            <span className="text-muted-foreground">
                                                Sin razón social registrada
                                            </span>
                                        )}
                                    </dd>
                                    <dt className="font-medium text-muted-foreground">RUT:</dt>
                                    <dd className="col-span-2">{formatRut(invoice.recipientRut)}</dd>
                                </dl>
                            </CardContent>
                        </Card>
                    </div>

                    <Card>
                        <CardHeader>
                            <CardTitle>Fechas</CardTitle>
                        </CardHeader>
                        <CardContent>
                            <dl className="grid grid-cols-3 gap-2 text-sm md:max-w-xl" data-testid="fechas-factura">
                                <dt className="font-medium text-muted-foreground">Emisión:</dt>
                                <dd className="col-span-2">{invoice.issueDate ? formatDate(invoice.issueDate) : '—'}</dd>
                                <dt className="font-medium text-muted-foreground">Vencimiento:</dt>
                                <dd className="col-span-2">
                                    {invoice.dueDate ? formatDate(invoice.dueDate) : '—'}
                                    {dueDateSourceLabel(invoice.dueDateSource) ? (
                                        <span className="ml-2 text-muted-foreground" data-testid="origen-vencimiento">
                                            ({dueDateSourceLabel(invoice.dueDateSource)})
                                        </span>
                                    ) : null}
                                </dd>
                            </dl>
                        </CardContent>
                    </Card>

                    <Card>
                        <CardHeader>
                            <CardTitle>Detalle</CardTitle>
                        </CardHeader>
                        <CardContent>
                            <Table>
                                <TableHeader>
                                    <TableRow>
                                        <TableHead>Descripción</TableHead>
                                        <TableHead className="text-right">Cant.</TableHead>
                                        <TableHead className="text-right">Precio Unit.</TableHead>
                                        <TableHead className="text-right">Total</TableHead>
                                    </TableRow>
                                </TableHeader>
                                <TableBody>
                                    {invoice.lines.map((line: InvoiceLine) => (
                                        <TableRow key={line.id}>
                                            <TableCell>{line.description}</TableCell>
                                            <TableCell className="text-right">{line.quantity}</TableCell>
                                            <TableCell className="text-right">{formatCLP(line.unitPrice)}</TableCell>
                                            <TableCell className="text-right">{formatCLP(line.lineTotal)}</TableCell>
                                        </TableRow>
                                    ))}
                                </TableBody>
                            </Table>

                            <div className="mt-6 flex flex-col items-end space-y-2">
                                <div className="flex justify-between w-48">
                                    <span className="text-muted-foreground">Neto:</span>
                                    <span className="font-medium">{formatCLP(invoice.netAmount)}</span>
                                </div>
                                <div className="flex justify-between w-48">
                                    <span className="text-muted-foreground">IVA:</span>
                                    <span className="font-medium">{formatCLP(invoice.taxAmount)}</span>
                                </div>
                                <div className="flex justify-between w-48 border-t pt-2">
                                    <span className="font-bold">Total:</span>
                                    <span className="font-bold text-lg">{formatCLP(invoice.totalAmount)}</span>
                                </div>
                            </div>
                        </CardContent>
                    </Card>
                </TabsContent>

                {/* Contabilidad Tab */}
                <TabsContent value="contabilidad" className="mt-6">
                    <AccountingEntryCard
                        entry={accountingEntry ?? null}
                        isLoading={isLoadingEntry}
                    />
                </TabsContent>

                {/* Trazabilidad Tab */}
                <TabsContent value="trazabilidad" className="mt-6">
                    <InvoiceAuditTrail
                        auditTrail={auditTrail}
                        isLoading={isLoadingAudit}
                    />
                </TabsContent>
            </Tabs>
        </div>
    );
}
