'use client';

import { useEffect, useMemo, useState, type FormEvent } from 'react';
import Link from 'next/link';
import { ArrowRightLeft, CheckCircle2, Info, Loader2, Lock } from 'lucide-react';
import { toast } from 'sonner';
import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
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
import { PageHeader } from '@/features/accounting/components/PageHeader';
import { EmptyState, ErrorState, TableSkeleton } from '@/features/accounting/components/DataStates';
import {
    useChartAccounts,
    usePendingReclassifications,
    useReclassify,
    useReverseReclassification,
    type ChartAccount,
    type PendingReclassAccount,
    type PendingReclassItem,
} from '@/features/accounting/hooks/useReclassification';
import { apiErrorMessage } from '@/lib/api-errors';
import { formatCLP, formatDate } from '@/lib/formatters';
import { APP_ROUTES } from '@/config/routes';

/** Cuentas que no pueden ser destino (las rechaza también el backend). */
const NOT_TARGETS = new Set(['4299', '5299', '110399']);

const TYPE_LABEL: Record<string, string> = {
    ASSET: 'Activo',
    LIABILITY: 'Pasivo',
    EQUITY: 'Patrimonio',
    REVENUE: 'Ingresos',
    GAIN: 'Otras ganancias',
    EXPENSE: 'Gastos',
};

/** Orden de los grupos del selector: primero el tipo natural de la cuenta transitoria. */
const typeOrder = (sourceCode: string) =>
    sourceCode === '4299'
        ? ['REVENUE', 'GAIN', 'LIABILITY', 'EQUITY', 'ASSET', 'EXPENSE']
        : ['EXPENSE', 'ASSET', 'LIABILITY', 'EQUITY', 'REVENUE', 'GAIN'];

const todayIso = () => {
    const now = new Date();
    return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`;
};

const selectClass =
    'flex h-10 w-full rounded-md border border-input bg-background px-3 py-2 text-sm ring-offset-background focus:outline-none focus:ring-2 focus:ring-ring focus:ring-offset-2';

const accountHelp: Record<string, string> = {
    '4299': 'Ingresos de caja o banco sin clasificar. Reclasifícalos a la cuenta que corresponda (ventas, otros ingresos, un préstamo, un aporte…).',
    '5299': 'Gastos pagados sin clasificar. Reclasifícalos a la cuenta de gasto o de activo que corresponda.',
};

export default function ReclassificationPage() {
    const pending = usePendingReclassifications();
    const [selected, setSelected] = useState<PendingReclassItem | null>(null);

    const total = (pending.data ?? []).reduce((sum, account) => sum + Number(account.pendingTotal ?? 0), 0);

    return (
        <div className="space-y-6">
            <PageHeader
                title="Reclasificación de cuentas por clasificar"
                description="Movimientos que quedaron en 4299 Ingresos por clasificar o 5299 Gastos por clasificar. Elige la cuenta correcta y se genera el asiento de reclasificación."
            />

            {pending.error ? (
                <ErrorState
                    message={apiErrorMessage(pending.error)}
                    onRetry={() => pending.refetch()}
                    retrying={pending.isFetching}
                />
            ) : pending.isLoading ? (
                <TableSkeleton rows={4} cols={6} />
            ) : total === 0 && (pending.data ?? []).every((a) => a.items.length === 0) ? (
                <EmptyState
                    icon={CheckCircle2}
                    title="No hay movimientos por clasificar"
                    description="Todo lo que entró a 4299 o 5299 ya fue reclasificado. Los movimientos de caja sin categoría aparecerán acá."
                />
            ) : (
                (pending.data ?? []).map((account) => (
                    <PendingAccountCard key={account.accountCode} account={account} onSelect={setSelected} />
                ))
            )}

            <ReclassifyDialog item={selected} onClose={() => setSelected(null)} />
        </div>
    );
}

function PendingAccountCard({
    account,
    onSelect,
}: {
    account: PendingReclassAccount;
    onSelect: (item: PendingReclassItem) => void;
}) {
    const balance = Number(account.balance ?? 0);
    const pendingTotal = Number(account.pendingTotal ?? 0);
    return (
        <Card data-testid={`reclasificacion-${account.accountCode}`}>
            <CardHeader className="space-y-2">
                <div className="flex flex-wrap items-baseline justify-between gap-2">
                    <CardTitle className="text-base font-semibold">
                        {account.accountCode} {account.accountName}
                    </CardTitle>
                    <p className="text-sm">
                        Pendiente{' '}
                        <span className="font-mono font-semibold tabular-nums" data-testid={`pendiente-${account.accountCode}`}>
                            {formatCLP(pendingTotal)}
                        </span>
                    </p>
                </div>
                <p className="text-sm text-muted-foreground">{accountHelp[account.accountCode]}</p>
                {balance !== pendingTotal && (
                    <p className="flex items-start gap-2 text-xs text-muted-foreground">
                        <Info aria-hidden="true" className="mt-0.5 h-3.5 w-3.5 shrink-0" />
                        El saldo contable de la cuenta es {formatCLP(balance)}: la diferencia con lo pendiente son
                        asientos manuales que ya la movieron o movimientos de períodos cerrados con asiento de cierre.
                    </p>
                )}
            </CardHeader>
            <CardContent className="p-0">
                {account.items.length === 0 ? (
                    <p className="px-6 pb-6 text-sm text-muted-foreground">Sin movimientos pendientes en esta cuenta.</p>
                ) : (
                    <div className="overflow-x-auto">
                        <Table>
                            <TableHeader>
                                <TableRow>
                                    <TableHead>Fecha</TableHead>
                                    <TableHead>Glosa</TableHead>
                                    <TableHead>Contraparte</TableHead>
                                    <TableHead className="text-right">Monto</TableHead>
                                    <TableHead className="text-right">Ya reclasificado</TableHead>
                                    <TableHead className="text-right">Pendiente</TableHead>
                                    <TableHead>
                                        <span className="sr-only">Acciones</span>
                                    </TableHead>
                                </TableRow>
                            </TableHeader>
                            <TableBody>
                                {account.items.map((item) => (
                                    <TableRow key={item.entryId} data-testid="movimiento-por-clasificar">
                                        <TableCell className="whitespace-nowrap">
                                            {formatDate(item.date)}
                                            {item.periodClosed && (
                                                <Badge variant="outline" className="ml-2 gap-1">
                                                    <Lock aria-hidden="true" className="h-3 w-3" /> Período cerrado
                                                </Badge>
                                            )}
                                        </TableCell>
                                        <TableCell className="max-w-xs truncate" title={item.description}>
                                            {item.description}
                                        </TableCell>
                                        <TableCell>
                                            {item.taxPayerName ?? '—'}
                                            {item.documentNumber ? (
                                                <span className="block text-xs text-muted-foreground">
                                                    Doc. {item.documentType ?? ''} {item.documentNumber}
                                                </span>
                                            ) : null}
                                        </TableCell>
                                        <TableCell className="text-right font-mono tabular-nums">
                                            {formatCLP(Number(item.originalAmount))}
                                        </TableCell>
                                        <TableCell className="text-right font-mono tabular-nums text-muted-foreground">
                                            {Number(item.reclassifiedAmount) > 0 ? formatCLP(Number(item.reclassifiedAmount)) : '—'}
                                        </TableCell>
                                        <TableCell className="text-right font-mono font-semibold tabular-nums">
                                            {formatCLP(Number(item.pendingAmount))}
                                        </TableCell>
                                        <TableCell>
                                            <Button size="sm" variant="outline" onClick={() => onSelect(item)}>
                                                <ArrowRightLeft aria-hidden="true" className="mr-2 h-4 w-4" />
                                                Reclasificar
                                            </Button>
                                        </TableCell>
                                    </TableRow>
                                ))}
                            </TableBody>
                        </Table>
                    </div>
                )}
            </CardContent>
        </Card>
    );
}

function groupAccounts(accounts: ChartAccount[], sourceCode: string) {
    const groups = new Map<string, ChartAccount[]>();
    for (const account of accounts) {
        if (NOT_TARGETS.has(account.code)) continue;
        const list = groups.get(account.type) ?? [];
        list.push(account);
        groups.set(account.type, list);
    }
    const order = typeOrder(sourceCode);
    return [...groups.entries()]
        .sort(([a], [b]) => (order.indexOf(a) === -1 ? 99 : order.indexOf(a)) - (order.indexOf(b) === -1 ? 99 : order.indexOf(b)))
        .map(([type, list]) => ({ type, accounts: list.sort((x, y) => x.code.localeCompare(y.code)) }));
}

function ReclassifyDialog({ item, onClose }: { item: PendingReclassItem | null; onClose: () => void }) {
    const accounts = useChartAccounts();
    const reclassify = useReclassify();
    const reverse = useReverseReclassification();
    const [target, setTarget] = useState('');
    const [amount, setAmount] = useState('');
    const [date, setDate] = useState('');
    const [description, setDescription] = useState('');

    const reset = reclassify.reset;
    useEffect(() => {
        if (!item) return;
        setTarget('');
        setAmount(String(Number(item.pendingAmount)));
        // Un movimiento de un período cerrado se reclasifica con fecha de hoy.
        setDate(item.periodClosed ? todayIso() : item.date);
        setDescription('');
        reset();
    }, [item, reset]);

    const groups = useMemo(
        () => (item && accounts.data ? groupAccounts(accounts.data, item.accountCode) : []),
        [accounts.data, item],
    );

    if (!item) return null;

    const pendingAmount = Number(item.pendingAmount);
    const value = Number(amount);
    const exceeds = Number.isFinite(value) && value > pendingAmount;
    const validAmount = Number.isFinite(value) && value > 0 && !exceeds;
    const targetAccount = accounts.data?.find((account) => account.code === target);
    const income = item.accountCode === '4299';
    const debitLine = income ? `${item.accountCode}` : target ? `${target} ${targetAccount?.name ?? ''}` : 'cuenta destino';
    const creditLine = income ? (target ? `${target} ${targetAccount?.name ?? ''}` : 'cuenta destino') : `${item.accountCode}`;

    const submit = async (event: FormEvent) => {
        event.preventDefault();
        if (!target || !validAmount || !date) return;
        try {
            const entry = await reclassify.mutateAsync({
                sourceEntryId: item.entryId,
                sourceAccountCode: item.accountCode,
                targetAccountCode: target,
                amount: value,
                date,
                description: description.trim() || undefined,
            });
            onClose();
            toast.success(`Reclasificado ${formatCLP(value)} a ${target}`, {
                description: `Asiento del ${formatDate(entry.entryDate)} generado.`,
                action: {
                    label: 'Deshacer',
                    onClick: () =>
                        reverse.mutate(entry.id, {
                            onSuccess: () => toast.success('Reclasificación reversada'),
                            onError: (error) =>
                                toast.error('No se pudo reversar', { description: apiErrorMessage(error) }),
                        }),
                },
            });
        } catch {
            // Se muestra en el diálogo.
        }
    };

    return (
        <Dialog open onOpenChange={(open) => !open && onClose()}>
            <DialogContent className="sm:max-w-xl">
                <DialogHeader>
                    <DialogTitle>Reclasificar movimiento de {item.accountCode}</DialogTitle>
                    <DialogDescription>
                        {formatDate(item.date)} · {item.description} · pendiente{' '}
                        <span className="font-mono">{formatCLP(pendingAmount)}</span>
                    </DialogDescription>
                </DialogHeader>
                <form className="space-y-4" onSubmit={submit} noValidate aria-label="Reclasificación">
                    <div className="space-y-2">
                        <Label htmlFor="reclas-destino">Cuenta destino</Label>
                        <select
                            id="reclas-destino"
                            className={selectClass}
                            value={target}
                            onChange={(e) => setTarget(e.target.value)}
                            disabled={accounts.isLoading}
                        >
                            <option value="">{accounts.isLoading ? 'Cargando plan de cuentas…' : 'Selecciona una cuenta…'}</option>
                            {groups.map((group) => (
                                <optgroup key={group.type} label={TYPE_LABEL[group.type] ?? group.type}>
                                    {group.accounts.map((account) => (
                                        <option key={account.code} value={account.code}>
                                            {account.code} {account.name}
                                        </option>
                                    ))}
                                </optgroup>
                            ))}
                        </select>
                        {accounts.error && (
                            <p role="alert" className="text-xs text-destructive">
                                No se pudo cargar el plan de cuentas: {apiErrorMessage(accounts.error)}
                            </p>
                        )}
                    </div>
                    <div className="grid gap-4 sm:grid-cols-2">
                        <div className="space-y-2">
                            <Label htmlFor="reclas-monto">Monto</Label>
                            <Input
                                id="reclas-monto"
                                type="number"
                                inputMode="numeric"
                                min={1}
                                max={pendingAmount}
                                step={1}
                                value={amount}
                                onChange={(e) => setAmount(e.target.value)}
                                error={exceeds ? `Supera lo pendiente (${formatCLP(pendingAmount)}).` : undefined}
                                helpText={!exceeds ? 'Puedes reclasificar una parte y el resto queda pendiente.' : undefined}
                            />
                        </div>
                        <div className="space-y-2">
                            <Label htmlFor="reclas-fecha">Fecha del asiento</Label>
                            <Input
                                id="reclas-fecha"
                                type="date"
                                value={date}
                                onChange={(e) => setDate(e.target.value)}
                                helpText={
                                    item.periodClosed
                                        ? 'El período del movimiento está cerrado: usa una fecha de un período abierto.'
                                        : 'Por omisión, la fecha del movimiento.'
                                }
                            />
                        </div>
                    </div>
                    <div className="space-y-2">
                        <Label htmlFor="reclas-glosa">Glosa (opcional)</Label>
                        <Input
                            id="reclas-glosa"
                            value={description}
                            maxLength={255}
                            onChange={(e) => setDescription(e.target.value)}
                            placeholder={`Reclasificación ${item.accountCode} → ${target || '…'}`}
                        />
                    </div>

                    <div className="rounded-lg border bg-muted/40 p-3 text-sm" data-testid="reclas-asiento">
                        <p className="mb-2 font-medium">Asiento que se generará</p>
                        <dl className="grid grid-cols-[auto_1fr_auto] gap-x-4 gap-y-1">
                            <dt className="text-muted-foreground">Debe</dt>
                            <dd>{debitLine}</dd>
                            <dd className="font-mono tabular-nums">{validAmount ? formatCLP(value) : '—'}</dd>
                            <dt className="text-muted-foreground">Haber</dt>
                            <dd>{creditLine}</dd>
                            <dd className="font-mono tabular-nums">{validAmount ? formatCLP(value) : '—'}</dd>
                        </dl>
                    </div>

                    {reclassify.error && (
                        <Alert variant="destructive" role="alert" data-testid="reclas-error">
                            <AlertTitle>No se reclasificó</AlertTitle>
                            <AlertDescription>{apiErrorMessage(reclassify.error)}</AlertDescription>
                        </Alert>
                    )}

                    <DialogFooter className="items-center gap-2 sm:justify-between">
                        <Link
                            href={APP_ROUTES.PROTECTED.ACCOUNTING.LEDGER}
                            className="text-sm text-primary underline-offset-4 hover:underline"
                        >
                            Ver libro diario
                        </Link>
                        <div className="flex gap-2">
                            <Button type="button" variant="outline" onClick={onClose}>
                                Cancelar
                            </Button>
                            <Button type="submit" disabled={!target || !validAmount || !date || reclassify.isPending}>
                                {reclassify.isPending && <Loader2 aria-hidden="true" className="mr-2 h-4 w-4 animate-spin" />}
                                Generar asiento
                            </Button>
                        </div>
                    </DialogFooter>
                </form>
            </DialogContent>
        </Dialog>
    );
}
