'use client';

import { useEffect, useState, type FormEvent } from 'react';
import { CheckCircle2, Loader2, Wallet } from 'lucide-react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import {
    Dialog,
    DialogContent,
    DialogDescription,
    DialogFooter,
    DialogHeader,
    DialogTitle,
} from '@/components/ui/dialog';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table';
import { httpStatusOf } from '@/lib/axios';
import { apiErrorCodeOf, apiErrorMessage } from '@/lib/api-errors';
import { invalidateFinancialQueries } from '@/lib/financial-queries';
import { formatCLP, formatDate } from '@/lib/formatters';
import {
    fetchInvoicesForLedger,
    fetchPartnerMovements,
    payableInvoices,
    paymentStatusLabel,
    registerPartnerPayment,
    todayIso,
    type PartnerPaymentResponse,
    type PayableInvoice,
    type PaymentAccount,
} from '../services/partner-payments';
import { EmptyState, ErrorState, TableSkeleton } from './DataStates';

/** Roles que pueden registrar pagos (los mismos del endpoint). */
export const PAYMENT_ROLES = ['ADMIN', 'ACCOUNTANT'];

export function canRegisterPayments(role: string | undefined | null): boolean {
    return !!role && PAYMENT_ROLES.includes(role);
}

interface PartnerInvoicesProps {
    rut: string;
    name: string;
    partnerType: string;
    canPay: boolean;
}

/** Facturas de una contraparte con su saldo y la acción "Registrar pago". */
export function PartnerInvoices({ rut, name, partnerType, canPay }: PartnerInvoicesProps) {
    const [selected, setSelected] = useState<PayableInvoice | null>(null);
    const movements = useQuery({
        queryKey: ['partner-movements', rut],
        queryFn: () => fetchPartnerMovements(rut),
    });
    const invoices = useQuery({
        queryKey: ['partner-ledger-invoices'],
        queryFn: fetchInvoicesForLedger,
    });

    const error = movements.error ?? invoices.error;
    if (error) {
        return (
            <ErrorState
                title="No se pudieron cargar las facturas"
                message={error instanceof Error ? error.message : 'Error desconocido'}
                onRetry={() => {
                    void movements.refetch();
                    void invoices.refetch();
                }}
                retrying={movements.isFetching || invoices.isFetching}
            />
        );
    }
    if (movements.isLoading || invoices.isLoading) {
        return <TableSkeleton rows={2} cols={5} className="p-4" />;
    }

    const rows = payableInvoices(rut, partnerType, invoices.data ?? [], movements.data ?? []);
    if (rows.length === 0) {
        return (
            <EmptyState
                title="Sin facturas con asiento"
                description="Esta contraparte no tiene facturas contabilizadas a las que registrar un pago."
            />
        );
    }

    const verb = partnerType === 'SUPPLIER' ? 'pago' : 'cobro';
    return (
        <>
            <Table aria-label={`Facturas de ${name}`}>
                <TableHeader>
                    <TableRow>
                        <TableHead>Folio</TableHead>
                        <TableHead>Fecha</TableHead>
                        <TableHead className="text-right">Total</TableHead>
                        <TableHead className="text-right">Saldo pendiente</TableHead>
                        <TableHead>Estado</TableHead>
                        {canPay && <TableHead className="text-right">Acción</TableHead>}
                    </TableRow>
                </TableHeader>
                <TableBody>
                    {rows.map((invoice) => (
                        <TableRow key={invoice.id} data-testid={`factura-${invoice.folio}`}>
                            <TableCell className="font-mono text-xs">{invoice.folio}</TableCell>
                            <TableCell className="text-muted-foreground">{formatDate(invoice.date)}</TableCell>
                            <TableCell className="text-right font-mono tabular-nums">
                                {formatCLP(invoice.totalAmount)}
                            </TableCell>
                            <TableCell className="text-right font-mono tabular-nums" data-testid="saldo-pendiente">
                                {formatCLP(invoice.pendingBalance)}
                            </TableCell>
                            <TableCell>
                                <Badge variant={invoice.status === 'PAID' ? 'success' : 'secondary'}>
                                    {paymentStatusLabel(invoice.status)}
                                </Badge>
                            </TableCell>
                            {canPay && (
                                <TableCell className="text-right">
                                    <Button
                                        size="sm"
                                        variant="outline"
                                        disabled={invoice.pendingBalance <= 0}
                                        onClick={() => setSelected(invoice)}
                                        aria-label={`Registrar ${verb} de la factura ${invoice.folio}`}
                                    >
                                        <Wallet aria-hidden="true" className="mr-1 h-4 w-4" />
                                        Registrar pago
                                    </Button>
                                </TableCell>
                            )}
                        </TableRow>
                    ))}
                </TableBody>
            </Table>
            {canPay && (
                <RegisterPaymentDialog
                    invoice={selected}
                    partnerName={name}
                    partnerRut={rut}
                    partnerType={partnerType}
                    onClose={() => setSelected(null)}
                />
            )}
        </>
    );
}

interface RegisterPaymentDialogProps {
    invoice: PayableInvoice | null;
    partnerName: string;
    partnerRut: string;
    partnerType: string;
    onClose: () => void;
}

type PaymentKind = 'PARCIAL' | 'TOTAL';

const selectClass =
    'flex h-10 w-full rounded-md border border-input bg-background px-3 py-2 text-sm ring-offset-background focus:outline-none focus:ring-2 focus:ring-ring focus:ring-offset-2';

/**
 * Diálogo de pago de una factura: parcial o total, BANCO o CAJA.
 *
 * <p>
 * F43: al abrirse lee el saldo actual de la factura (no el de la lista, que
 * puede estar desfasado), no deja registrar un monto mayor que ese saldo, y
 * después de registrar el pago invalida cuentas corrientes, facturas, tesorería
 * y panel. Los errores del backend se traducen por código
 * (`PAYMENT_EXCEEDS_BALANCE`) con el mensaje del backend como respaldo.
 * </p>
 */
export function RegisterPaymentDialog({
    invoice,
    partnerName,
    partnerRut,
    partnerType,
    onClose,
}: RegisterPaymentDialogProps) {
    const queryClient = useQueryClient();
    const [fecha, setFecha] = useState(todayIso());
    const [kind, setKind] = useState<PaymentKind>('PARCIAL');
    const [monto, setMonto] = useState('');
    const [cuenta, setCuenta] = useState<PaymentAccount>('BANCO');
    const [result, setResult] = useState<PartnerPaymentResponse | null>(null);

    // Cada vez que se abre para una factura, el formulario parte de cero.
    useEffect(() => {
        setFecha(todayIso());
        setKind('PARCIAL');
        setMonto('');
        setCuenta('BANCO');
        setResult(null);
    }, [invoice?.id]);

    // Saldo actual de la factura, leído al abrir el diálogo (sin caché).
    const fresh = useQuery({
        queryKey: ['payment-fresh-balance', partnerRut, invoice?.id ?? null],
        enabled: Boolean(invoice),
        staleTime: 0,
        gcTime: 0,
        queryFn: async () => {
            const [movements, invoices] = await Promise.all([
                fetchPartnerMovements(partnerRut),
                fetchInvoicesForLedger(),
            ]);
            // La tabla de la contraparte usa estos mismos datos: queda al día también.
            queryClient.setQueryData(['partner-movements', partnerRut], movements);
            queryClient.setQueryData(['partner-ledger-invoices'], invoices);
            return payableInvoices(partnerRut, partnerType, invoices, movements).find(
                (row) => row.id === invoice?.id,
            ) ?? null;
        },
    });

    const mutation = useMutation({
        mutationFn: registerPartnerPayment,
        onSuccess: (response) => {
            setResult(response);
            // Todo lo que muestra saldos se recarga ya, salvo la lista de
            // contrapartes: con un pago total la contraparte puede salir de ella y
            // desmontar el diálogo antes de que se lea el resultado (va al cerrar).
            void invalidateFinancialQueries(queryClient, { includePartnerLedger: false });
        },
        onError: (error) => {
            // Si el backend dice que el saldo es otro, se vuelve a leer.
            if (apiErrorCodeOf(error) === 'PAYMENT_EXCEEDS_BALANCE' || httpStatusOf(error) === 422) {
                void fresh.refetch();
            }
        },
    });

    const close = () => {
        if (result) {
            void queryClient.invalidateQueries({ queryKey: ['partner-ledger'] });
        }
        onClose();
    };

    const reset = mutation.reset;
    useEffect(() => reset(), [invoice?.id, reset]);

    if (!invoice) return null;

    // Mientras llega el saldo actual se usa el de la lista, pero no se deja pagar.
    const loadingBalance = fresh.isFetching && fresh.data === undefined;
    const balance = fresh.data ? fresh.data.pendingBalance : fresh.data === null ? 0 : invoice.pendingBalance;
    const amount = kind === 'TOTAL' ? balance : Number(monto);
    const exceedsBalance = Number.isFinite(amount) && amount > balance;
    const validAmount = Number.isFinite(amount) && amount > 0 && !exceedsBalance;
    const shownBalance = result ? result.saldoPendiente : balance;

    const submit = (event: FormEvent) => {
        event.preventDefault();
        if (!validAmount || !fecha || loadingBalance) return;
        mutation.mutate({ invoiceId: invoice.id, fecha, monto: amount, cuenta });
    };

    const status = mutation.error ? httpStatusOf(mutation.error) : undefined;
    const errorTitle =
        status === 422
            ? 'El pago no se registró'
            : status === 404
              ? 'La factura no existe en tu empresa'
              : 'No se pudo registrar el pago';

    return (
        <Dialog open onOpenChange={(open) => !open && close()}>
            <DialogContent>
                <DialogHeader>
                    <DialogTitle>Registrar pago · factura {invoice.folio}</DialogTitle>
                    <DialogDescription>
                        {partnerName} · total {formatCLP(invoice.totalAmount)} · saldo pendiente{' '}
                        <span data-testid="saldo-dialogo">
                            {loadingBalance ? 'consultando…' : formatCLP(shownBalance)}
                        </span>
                    </DialogDescription>
                </DialogHeader>

                {result ? (
                    <div className="space-y-4">
                        <Alert role="status" data-testid="pago-registrado">
                            <CheckCircle2 aria-hidden="true" className="h-4 w-4" />
                            <AlertTitle>Pago registrado</AlertTitle>
                            <AlertDescription>
                                <dl className="mt-2 grid grid-cols-2 gap-x-4 gap-y-1 text-sm">
                                    <dt className="text-muted-foreground">Monto</dt>
                                    <dd className="font-mono tabular-nums">
                                        {formatCLP(result.monto)} ({result.cuenta === 'CAJA' ? 'Caja' : 'Banco'})
                                    </dd>
                                    <dt className="text-muted-foreground">Saldo anterior</dt>
                                    <dd className="font-mono tabular-nums">{formatCLP(result.saldoAnterior)}</dd>
                                    <dt className="text-muted-foreground">Saldo pendiente</dt>
                                    <dd className="font-mono tabular-nums" data-testid="resultado-saldo">
                                        {formatCLP(result.saldoPendiente)}
                                    </dd>
                                    <dt className="text-muted-foreground">Estado de la factura</dt>
                                    <dd data-testid="resultado-estado">{paymentStatusLabel(result.estadoFactura)}</dd>
                                </dl>
                            </AlertDescription>
                        </Alert>
                        <DialogFooter>
                            <Button onClick={close}>Cerrar</Button>
                        </DialogFooter>
                    </div>
                ) : (
                    <form className="space-y-4" onSubmit={submit} noValidate>
                        <fieldset className="space-y-2">
                            <legend className="text-sm font-medium">Tipo de pago</legend>
                            <div className="flex gap-4 text-sm">
                                <label className="flex items-center gap-2">
                                    <input
                                        type="radio"
                                        name="tipo-pago"
                                        value="PARCIAL"
                                        checked={kind === 'PARCIAL'}
                                        onChange={() => setKind('PARCIAL')}
                                    />
                                    Pago parcial
                                </label>
                                <label className="flex items-center gap-2">
                                    <input
                                        type="radio"
                                        name="tipo-pago"
                                        value="TOTAL"
                                        checked={kind === 'TOTAL'}
                                        onChange={() => setKind('TOTAL')}
                                    />
                                    Pago total ({formatCLP(balance)})
                                </label>
                            </div>
                        </fieldset>

                        <div className="space-y-2">
                            <Label htmlFor="pago-monto">Monto</Label>
                            <Input
                                id="pago-monto"
                                type="number"
                                inputMode="numeric"
                                min={1}
                                max={balance}
                                step={1}
                                value={kind === 'TOTAL' ? String(balance) : monto}
                                onChange={(event) => setMonto(event.target.value)}
                                disabled={kind === 'TOTAL'}
                                aria-invalid={exceedsBalance || undefined}
                                aria-describedby={exceedsBalance ? 'pago-monto-error' : undefined}
                                required
                            />
                            {exceedsBalance && (
                                <p id="pago-monto-error" role="alert" className="text-sm text-destructive" data-testid="pago-monto-excede">
                                    El monto ({formatCLP(amount)}) supera el saldo pendiente de la factura (
                                    {formatCLP(balance)}).
                                </p>
                            )}
                        </div>

                        <div className="grid grid-cols-2 gap-4">
                            <div className="space-y-2">
                                <Label htmlFor="pago-fecha">Fecha</Label>
                                <Input
                                    id="pago-fecha"
                                    type="date"
                                    value={fecha}
                                    onChange={(event) => setFecha(event.target.value)}
                                    required
                                />
                            </div>
                            <div className="space-y-2">
                                <Label htmlFor="pago-cuenta">Cuenta</Label>
                                <select
                                    id="pago-cuenta"
                                    className={selectClass}
                                    value={cuenta}
                                    onChange={(event) => setCuenta(event.target.value as PaymentAccount)}
                                >
                                    <option value="BANCO">Banco</option>
                                    <option value="CAJA">Caja</option>
                                </select>
                            </div>
                        </div>

                        {mutation.error && (
                            <Alert variant="destructive" role="alert" data-testid="pago-error">
                                <AlertTitle>{errorTitle}</AlertTitle>
                                <AlertDescription>
                                    {apiErrorMessage(mutation.error, 'Error desconocido')}
                                </AlertDescription>
                            </Alert>
                        )}

                        <DialogFooter>
                            <Button type="button" variant="outline" onClick={close}>
                                Cancelar
                            </Button>
                            <Button type="submit" disabled={!validAmount || !fecha || loadingBalance || mutation.isPending}>
                                {mutation.isPending && (
                                    <Loader2 aria-hidden="true" className="mr-2 h-4 w-4 animate-spin" />
                                )}
                                Registrar pago
                            </Button>
                        </DialogFooter>
                    </form>
                )}
            </DialogContent>
        </Dialog>
    );
}
