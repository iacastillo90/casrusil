"use client";

import { useState } from "react";
import { useForm, useFieldArray, Controller } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { toast } from "sonner";
import { Loader2, Plus, Trash2 } from "lucide-react";
import { useQueryClient } from "@tanstack/react-query";

import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle, CardDescription } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { buildIssueInvoiceRequest, invoiceService, normalizeRut } from "@/features/invoicing/services/invoice.service";
import type { InvoiceDraft } from "@/features/invoicing/services/invoiceDraft.service";
import { useRouter } from "next/navigation";

const RUT_PATTERN = /^\d{1,8}-[\dK]$/;

const invoiceFormSchema = z.object({
    type: z.enum(["FACTURA", "BOLETA"]),
    clientRut: z.string(),
    clientName: z.string().max(100, "Máximo 100 caracteres").optional(),
    lines: z.array(z.object({
        description: z.string().min(1, "La descripción es obligatoria").max(80, "Máximo 80 caracteres (SII)"),
        quantity: z.coerce.number().positive("La cantidad debe ser mayor a 0"),
        unitPrice: z.coerce.number().positive("El precio debe ser mayor a 0"),
    })).min(1, "Debe agregar al menos una línea"),
}).superRefine((data, ctx) => {
    const rut = normalizeRut(data.clientRut);
    if (data.type === "FACTURA" && !rut) {
        ctx.addIssue({ code: "custom", path: ["clientRut"], message: "La factura necesita el RUT del cliente" });
    } else if (rut && !RUT_PATTERN.test(rut)) {
        ctx.addIssue({ code: "custom", path: ["clientRut"], message: "RUT inválido (ej: 76086428-5)" });
    }
});

// Con z.coerce la entrada (texto del input) y la salida (número) son tipos distintos.
type InvoiceFormInput = z.input<typeof invoiceFormSchema>;
type InvoiceFormData = z.output<typeof invoiceFormSchema>;

interface InvoiceFormProps {
    /** Borrador del que sale la factura: precarga el formulario y queda emitido al guardar. */
    draft?: InvoiceDraft;
    onClose?: () => void;
}

const clp = (n: number) => `$${Math.round(n).toLocaleString("es-CL")}`;

/**
 * Emisión de factura o boleta de venta. El folio sale del CAF autorizado y el emisor de la empresa,
 * ambos en el backend.
 */
export function InvoiceForm({ draft, onClose }: InvoiceFormProps) {
    const [isSubmitting, setIsSubmitting] = useState(false);
    const router = useRouter();
    const queryClient = useQueryClient();

    const {
        control,
        register,
        handleSubmit,
        formState: { errors },
        watch,
    } = useForm<InvoiceFormInput, unknown, InvoiceFormData>({
        resolver: zodResolver(invoiceFormSchema),
        defaultValues: {
            type: "FACTURA",
            clientRut: draft?.receiverRut ?? "",
            clientName: draft?.receiverName ?? "",
            lines: draft?.lines?.length
                ? draft.lines.map((l) => ({ description: l.description, quantity: l.quantity, unitPrice: l.unitPrice }))
                : [{ description: "", quantity: 1, unitPrice: 0 }],
        },
    });

    const { fields, append, remove } = useFieldArray({ control, name: "lines" });

    const onSubmit = async (data: InvoiceFormData) => {
        setIsSubmitting(true);
        try {
            const invoice = await invoiceService.issueInvoice(buildIssueInvoiceRequest(data, new Date(), draft?.id));
            toast.success(`Documento emitido con folio ${invoice.folio}`);
            await queryClient.invalidateQueries({ queryKey: ["invoice-drafts"] });
            await queryClient.invalidateQueries({ queryKey: ["invoices"] });
            if (onClose) {
                onClose();
            } else {
                router.push("/invoices");
            }
        } catch (error) {
            toast.error("No se pudo emitir", {
                description: error instanceof Error ? error.message : "Inténtalo nuevamente",
            });
        } finally {
            setIsSubmitting(false);
        }
    };

    const watchedLines = watch("lines");
    const netAmount = watchedLines.reduce(
        (sum, line) => sum + Math.round((Number(line.quantity) || 0) * (Number(line.unitPrice) || 0)), 0);
    const taxAmount = Math.round(netAmount * 0.19);
    const totalAmount = netAmount + taxAmount;

    return (
        <form onSubmit={handleSubmit(onSubmit)} className="space-y-6">
            <Card>
                <CardHeader>
                    <CardTitle>{draft ? "Emitir desde borrador" : "Emitir documento"}</CardTitle>
                    <CardDescription>
                        {draft
                            ? "Revisa los datos del borrador antes de emitir. Al emitir, el borrador queda cerrado."
                            : "El folio se toma del CAF autorizado por el SII y el emisor es tu empresa."}
                    </CardDescription>
                </CardHeader>
                <CardContent className="space-y-4">
                    <div className="space-y-2">
                        <Label htmlFor="type">Tipo de documento</Label>
                        <Controller
                            name="type"
                            control={control}
                            render={({ field }) => (
                                <Select value={field.value} onValueChange={field.onChange} disabled={isSubmitting}>
                                    <SelectTrigger id="type">
                                        <SelectValue placeholder="Selecciona el tipo..." />
                                    </SelectTrigger>
                                    <SelectContent>
                                        <SelectItem value="FACTURA">Factura electrónica (33)</SelectItem>
                                        <SelectItem value="BOLETA">Boleta electrónica (39)</SelectItem>
                                    </SelectContent>
                                </Select>
                            )}
                        />
                    </div>

                    <div className="grid gap-4 md:grid-cols-2">
                        <div className="space-y-2">
                            <Label htmlFor="clientRut">RUT del cliente</Label>
                            <Input id="clientRut" placeholder="Ej: 76086428-5" {...register("clientRut")} disabled={isSubmitting} />
                            {errors.clientRut && <p className="text-sm text-destructive">{errors.clientRut.message}</p>}
                        </div>
                        <div className="space-y-2">
                            <Label htmlFor="clientName">Razón social del cliente</Label>
                            <Input id="clientName" {...register("clientName")} disabled={isSubmitting} />
                            {errors.clientName && <p className="text-sm text-destructive">{errors.clientName.message}</p>}
                        </div>
                    </div>

                    <div className="space-y-4">
                        <div className="flex justify-between items-center">
                            <h3 className="text-lg font-medium">Líneas</h3>
                            <Button type="button" variant="outline" size="sm" disabled={isSubmitting}
                                onClick={() => append({ description: "", quantity: 1, unitPrice: 0 })}>
                                <Plus className="h-4 w-4 mr-1" />
                                Agregar línea
                            </Button>
                        </div>

                        {fields.map((field, index) => (
                            <Card key={field.id} className="p-4">
                                <div className="grid grid-cols-1 md:grid-cols-[2fr_1fr_1fr_auto] gap-4 items-end">
                                    <div>
                                        <Label htmlFor={`lines.${index}.description`}>Descripción</Label>
                                        <Input id={`lines.${index}.description`} {...register(`lines.${index}.description` as const)}
                                            disabled={isSubmitting} />
                                        {errors.lines?.[index]?.description && (
                                            <p className="text-sm text-destructive mt-1">{errors.lines[index]!.description?.message}</p>
                                        )}
                                    </div>
                                    <div>
                                        <Label htmlFor={`lines.${index}.quantity`}>Cantidad</Label>
                                        <Input id={`lines.${index}.quantity`} type="number" min={0} step="any"
                                            {...register(`lines.${index}.quantity` as const)} disabled={isSubmitting} />
                                        {errors.lines?.[index]?.quantity && (
                                            <p className="text-sm text-destructive mt-1">{errors.lines[index]!.quantity?.message}</p>
                                        )}
                                    </div>
                                    <div>
                                        <Label htmlFor={`lines.${index}.unitPrice`}>Precio neto</Label>
                                        <Input id={`lines.${index}.unitPrice`} type="number" min={0} step="any"
                                            {...register(`lines.${index}.unitPrice` as const)} disabled={isSubmitting} />
                                        {errors.lines?.[index]?.unitPrice && (
                                            <p className="text-sm text-destructive mt-1">{errors.lines[index]!.unitPrice?.message}</p>
                                        )}
                                    </div>
                                    <Button type="button" variant="ghost" size="icon" aria-label="Quitar línea"
                                        onClick={() => remove(index)} disabled={isSubmitting || fields.length === 1}>
                                        <Trash2 className="h-4 w-4" />
                                    </Button>
                                </div>
                            </Card>
                        ))}

                        {errors.lines?.message && <p className="text-sm text-destructive">{errors.lines.message}</p>}
                    </div>

                    <div className="bg-muted p-4 rounded-lg space-y-2">
                        <div className="flex justify-between"><span>Neto:</span><span className="font-mono">{clp(netAmount)}</span></div>
                        <div className="flex justify-between"><span>IVA (19%):</span><span className="font-mono">{clp(taxAmount)}</span></div>
                        <div className="flex justify-between border-t pt-2 font-bold">
                            <span>Total:</span><span className="font-mono text-lg">{clp(totalAmount)}</span>
                        </div>
                    </div>
                </CardContent>
            </Card>

            <div className="flex justify-end gap-2">
                {onClose && (
                    <Button type="button" variant="outline" onClick={onClose} disabled={isSubmitting}>Cancelar</Button>
                )}
                <Button type="submit" disabled={isSubmitting}>
                    {isSubmitting && <Loader2 className="mr-2 h-4 w-4 animate-spin" />}
                    Emitir
                </Button>
            </div>
        </form>
    );
}
