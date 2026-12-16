"use client";

import { useMemo, useState } from "react";
import {
    Dialog,
    DialogContent,
    DialogDescription,
    DialogFooter,
    DialogHeader,
    DialogTitle,
    DialogTrigger,
} from "@/components/ui/dialog";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Plus, Trash2, Loader2, ShoppingCart } from "lucide-react";
import { toast } from "sonner";
import { useCatalog, useCreateOrder } from "../hooks/useB2b";
import { orderTotals } from "../services/b2b.service";
import { formatCLP } from "@/lib/formatters";

interface DraftItem {
    key: number;
    productId: string;
    quantity: string;
}

let nextKey = 1;

const emptyItem = (): DraftItem => ({ key: nextKey++, productId: "", quantity: "1" });

export function NewOrderModal() {
    const [open, setOpen] = useState(false);
    const [items, setItems] = useState<DraftItem[]>([emptyItem()]);
    const { data: catalog = [], isLoading: loadingCatalog } = useCatalog(open);
    const { mutate: createOrder, isPending } = useCreateOrder();

    const byId = useMemo(() => new Map(catalog.map(p => [String(p.productId), p])), [catalog]);

    const net = useMemo(
        () => items.reduce((acc, item) => {
            const product = byId.get(item.productId);
            const quantity = Number(item.quantity);
            if (!product || !Number.isInteger(quantity) || quantity < 1) return acc;
            return acc + Math.round(product.netPrice * quantity);
        }, 0),
        [items, byId]
    );
    const totals = orderTotals(net);

    const reset = () => setItems([emptyItem()]);

    const updateItem = (key: number, patch: Partial<Omit<DraftItem, "key">>) => {
        setItems(current => current.map(item => (item.key === key ? { ...item, ...patch } : item)));
    };

    const removeItem = (key: number) => {
        setItems(current => (current.length === 1 ? current : current.filter(item => item.key !== key)));
    };

    const handleSubmit = () => {
        const payloadItems = items.map(item => ({
            productId: Number(item.productId),
            quantity: Number(item.quantity),
        }));

        if (payloadItems.some(item => !item.productId || !Number.isInteger(item.quantity) || item.quantity < 1)) {
            toast.error("Elegí un producto en cada línea y una cantidad entera mayor a 0.");
            return;
        }
        const overStock = items.find(item => {
            const product = byId.get(item.productId);
            return product && Number(item.quantity) > product.stock;
        });
        if (overStock) {
            toast.error(`No hay stock suficiente de ${byId.get(overStock.productId)?.name}.`);
            return;
        }

        createOrder({ items: payloadItems }, {
            onSuccess: (order) => {
                toast.success(`Pedido creado por ${formatCLP(order.totalAmount)} con IVA.`);
                reset();
                setOpen(false);
            },
            onError: (error) => toast.error(error instanceof Error && error.message
                ? error.message
                : "No se pudo crear el pedido. Intentá nuevamente."),
        });
    };

    return (
        <Dialog open={open} onOpenChange={(next) => { setOpen(next); if (!next) reset(); }}>
            <DialogTrigger asChild>
                <Button>
                    <ShoppingCart className="mr-2 h-4 w-4" /> Nuevo Pedido
                </Button>
            </DialogTrigger>
            <DialogContent className="max-w-2xl">
                <DialogHeader>
                    <DialogTitle>Nuevo Pedido</DialogTitle>
                    <DialogDescription>
                        Elegí productos del catálogo. Los precios son netos y el pedido suma IVA 19%.
                    </DialogDescription>
                </DialogHeader>

                {loadingCatalog ? (
                    <p className="py-6 text-center text-sm text-muted-foreground">Cargando catálogo...</p>
                ) : catalog.length === 0 ? (
                    <p className="py-6 text-center text-sm text-muted-foreground">
                        No hay productos con precio de venta en el catálogo.
                    </p>
                ) : (
                    <div className="grid gap-4 py-2">
                        {items.map((item, index) => {
                            const product = byId.get(item.productId);
                            return (
                                <div key={item.key} className="grid grid-cols-12 items-end gap-2">
                                    <div className="col-span-7 grid gap-2">
                                        <Label htmlFor={`product-${item.key}`}>Producto {index + 1}</Label>
                                        <select
                                            id={`product-${item.key}`}
                                            className="h-10 rounded-md border border-input bg-background px-3 text-sm"
                                            value={item.productId}
                                            onChange={event => updateItem(item.key, { productId: event.target.value })}
                                        >
                                            <option value="">Elegí un producto</option>
                                            {catalog.map(p => (
                                                <option key={p.productId} value={p.productId} disabled={p.stock <= 0}>
                                                    {p.name} · {formatCLP(p.netPrice)} neto{p.stock <= 0 ? " · sin stock" : ""}
                                                </option>
                                            ))}
                                        </select>
                                    </div>
                                    <div className="col-span-2 grid gap-2">
                                        <Label htmlFor={`quantity-${item.key}`}>Cantidad</Label>
                                        <Input
                                            id={`quantity-${item.key}`}
                                            type="number"
                                            min={1}
                                            max={product?.stock}
                                            step={1}
                                            value={item.quantity}
                                            onChange={event => updateItem(item.key, { quantity: event.target.value })}
                                        />
                                    </div>
                                    <div className="col-span-2 text-right text-sm pb-2">
                                        {product ? formatCLP(Math.round(product.netPrice * (Number(item.quantity) || 0))) : "—"}
                                    </div>
                                    <div className="col-span-1 flex justify-end">
                                        <Button
                                            type="button"
                                            variant="ghost"
                                            size="icon"
                                            disabled={items.length === 1}
                                            onClick={() => removeItem(item.key)}
                                            aria-label={`Quitar producto ${index + 1}`}
                                        >
                                            <Trash2 className="h-4 w-4" />
                                        </Button>
                                    </div>
                                </div>
                            );
                        })}

                        <Button type="button" variant="outline" className="w-fit"
                            onClick={() => setItems(current => [...current, emptyItem()])}>
                            <Plus className="mr-2 h-4 w-4" /> Agregar producto
                        </Button>

                        <div className="grid gap-1 border-t pt-4 text-sm">
                            <div className="flex justify-between"><span>Neto</span><span>{formatCLP(totals.net)}</span></div>
                            <div className="flex justify-between"><span>IVA 19%</span><span>{formatCLP(totals.tax)}</span></div>
                            <div className="flex justify-between text-lg font-semibold">
                                <span>Total</span><span>{formatCLP(totals.total)}</span>
                            </div>
                        </div>
                    </div>
                )}

                <DialogFooter>
                    <Button variant="outline" onClick={() => setOpen(false)} disabled={isPending}>
                        Cancelar
                    </Button>
                    <Button onClick={handleSubmit} disabled={isPending || catalog.length === 0}>
                        {isPending ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}
                        Crear pedido
                    </Button>
                </DialogFooter>
            </DialogContent>
        </Dialog>
    );
}
