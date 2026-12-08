"use client";

import React, { useRef, useState } from 'react';
import {
    useBankConnections,
    useBankTransactions,
    useSyncBankTransactions,
    useConnectBank,
    useReconcileTransaction,
    useIgnoreTransaction,
    useImportStatement,
    useBankMatches,
} from '@/features/banking/hooks/useBanking';
import { Card, CardHeader, CardTitle, CardContent } from '@/components/ui/card';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { Badge } from '@/components/ui/badge';
import { Building2, RefreshCw, CheckCircle2, XCircle, Clock, Upload, Lightbulb } from 'lucide-react';
import { BankConnection, BankTransaction, type BankImportResult } from '@/features/banking/services/banking.service';
import { formatCLP, formatDate } from '@/lib/formatters';
import { toast } from 'sonner';

const importSummary = (result: BankImportResult | null | undefined) =>
    result?.message ??
    (result ? `${result.imported} movimiento(s) nuevos · ${result.duplicates} repetido(s)` : undefined);

/** Sugerencias de asientos de Banco para un movimiento (`/matches`, #56). */
function MatchSuggestions({ tx, onDone }: { tx: BankTransaction; onDone: () => void }) {
    const matches = useBankMatches(tx.id);
    const reconcile = useReconcileTransaction();

    if (matches.isLoading) {
        return <p className="text-sm text-muted-foreground">Buscando asientos con el mismo monto…</p>;
    }
    if (matches.isError) {
        return <p className="text-sm text-destructive">No se pudieron buscar sugerencias.</p>;
    }
    if (!matches.data || matches.data.length === 0) {
        return (
            <p className="text-sm text-muted-foreground" data-testid="matches-empty">
                No hay asientos de Banco con el mismo monto en ±5 días. Registra el asiento o concilia
                el movimiento sin asiento.
            </p>
        );
    }
    return (
        <ul className="space-y-2" data-testid="matches-list">
            {matches.data.map((match) => (
                <li key={match.entryId} className="flex items-center justify-between gap-3 rounded-md border p-2 text-sm">
                    <div>
                        <p className="font-medium">{match.gloss || 'Asiento sin glosa'}</p>
                        <p className="text-xs text-muted-foreground">
                            {formatDate(match.date)} · {formatCLP(Number(match.amount))}
                        </p>
                    </div>
                    <Button
                        size="sm"
                        variant="outline"
                        loading={reconcile.isPending}
                        onClick={() =>
                            reconcile.mutate(
                                { id: tx.id, accountingEntryId: match.entryId },
                                {
                                    onSuccess: () => {
                                        toast.success('Movimiento conciliado con el asiento');
                                        onDone();
                                    },
                                    onError: (error) =>
                                        toast.error('No se pudo conciliar', {
                                            description: error instanceof Error ? error.message : undefined,
                                        }),
                                },
                            )
                        }
                    >
                        Conciliar con este asiento
                    </Button>
                </li>
            ))}
        </ul>
    );
}

export default function BankingReconciliationPage() {
    const { data: connections, isLoading: isLoadingConns } = useBankConnections();
    const { data: transactions, isLoading: isLoadingTx } = useBankTransactions();
    const syncTransactions = useSyncBankTransactions();
    const connectBank = useConnectBank();
    const reconcileTransaction = useReconcileTransaction();
    const ignoreTransaction = useIgnoreTransaction();
    const importStatement = useImportStatement();

    const [bankName, setBankName] = useState('');
    const [accountNumber, setAccountNumber] = useState('');
    const [importBank, setImportBank] = useState('');
    const [importAccount, setImportAccount] = useState('');
    const [file, setFile] = useState<File | null>(null);
    const fileRef = useRef<HTMLInputElement>(null);
    const [openMatches, setOpenMatches] = useState<string | null>(null);

    const handleConnect = (e: React.FormEvent) => {
        e.preventDefault();
        connectBank.mutate({ bankName, accountNumber }, {
            onSuccess: () => {
                setBankName('');
                setAccountNumber('');
            },
            onError: (error) =>
                toast.error('No se pudo conectar el banco', {
                    description: error instanceof Error ? error.message : undefined,
                }),
        });
    };

    // POST /banking/sync devuelve {imported, duplicates, message} desde #56;
    // 422 sin bancos conectados o sin proveedor configurado.
    const handleSync = () => {
        if (!connections || connections.length === 0) {
            toast.info('No hay bancos conectados', {
                description: 'Conecta una cuenta bancaria o importa la cartola en CSV.',
            });
            return;
        }
        syncTransactions.mutate(undefined, {
            onSuccess: (result) =>
                toast.success('Sincronización con los bancos terminada', {
                    description: importSummary(result) ?? 'Los movimientos nuevos aparecen en la lista de pendientes.',
                }),
            onError: (error) =>
                toast.error('No se pudo sincronizar con los bancos', {
                    description: error instanceof Error ? error.message : undefined,
                }),
        });
    };

    const handleImport = (e: React.FormEvent) => {
        e.preventDefault();
        if (!file) {
            toast.error('Elige el archivo CSV de la cartola');
            return;
        }
        importStatement.mutate(
            { file, bankName: importBank.trim(), accountNumber: importAccount.trim() },
            {
                onSuccess: (result) => {
                    toast.success('Cartola importada', { description: importSummary(result) });
                    setFile(null);
                    if (fileRef.current) fileRef.current.value = '';
                },
                onError: (error) =>
                    toast.error('No se pudo importar la cartola', {
                        description: error instanceof Error ? error.message : undefined,
                    }),
            },
        );
    };

    if (isLoadingConns || isLoadingTx) {
        return <div className="p-8 text-center text-muted-foreground">Cargando la conciliación bancaria…</div>;
    }

    const unreconciledTx = transactions?.filter(t => t.status === 'UNRECONCILED') || [];

    return (
        <div className="space-y-6">
            <div className="flex justify-between items-center">
                <div>
                    <h1 className="text-2xl font-bold tracking-tight">Conciliación bancaria</h1>
                    <p className="text-muted-foreground">
                        Movimientos reales de tus bancos: sincronizados desde una cuenta conectada o importados desde la cartola.
                    </p>
                </div>
                <Button onClick={handleSync} disabled={syncTransactions.isPending}>
                    <RefreshCw className={`mr-2 h-4 w-4 ${syncTransactions.isPending ? 'animate-spin' : ''}`} />
                    Sincronizar bancos
                </Button>
            </div>

            <div className="grid grid-cols-1 md:grid-cols-3 gap-6">
                <div className="space-y-6 md:col-span-1">
                    <Card>
                        <CardHeader>
                            <CardTitle className="text-lg flex items-center">
                                <Upload className="mr-2 h-5 w-5 text-indigo-600" />
                                Importar cartola (CSV)
                            </CardTitle>
                        </CardHeader>
                        <CardContent>
                            <form onSubmit={handleImport} className="space-y-3" data-testid="statement-import">
                                <div className="space-y-1.5">
                                    <Label htmlFor="statement-file">Archivo CSV</Label>
                                    <Input
                                        id="statement-file"
                                        ref={fileRef}
                                        type="file"
                                        accept=".csv,text/csv"
                                        onChange={(e) => setFile(e.target.files?.[0] ?? null)}
                                    />
                                    <p className="text-xs text-muted-foreground">
                                        Columnas: fecha, descripción y monto (o cargo y abono). Hasta 2 MB.
                                    </p>
                                </div>
                                <div className="space-y-1.5">
                                    <Label htmlFor="statement-bank">Banco</Label>
                                    <Input id="statement-bank" value={importBank} onChange={(e) => setImportBank(e.target.value)} required />
                                </div>
                                <div className="space-y-1.5">
                                    <Label htmlFor="statement-account">Número de cuenta</Label>
                                    <Input id="statement-account" value={importAccount} onChange={(e) => setImportAccount(e.target.value)} required />
                                </div>
                                <Button type="submit" className="w-full" loading={importStatement.isPending}>
                                    Importar cartola
                                </Button>
                            </form>
                        </CardContent>
                    </Card>

                    <Card>
                        <CardHeader>
                            <CardTitle className="text-lg flex items-center">
                                <Building2 className="mr-2 h-5 w-5 text-indigo-600" />
                                Bancos conectados
                            </CardTitle>
                        </CardHeader>
                        <CardContent className="space-y-4">
                            {connections?.length === 0 ? (
                                <p className="text-sm text-muted-foreground">Todavía no hay bancos conectados.</p>
                            ) : null}
                            {connections?.map((conn: BankConnection) => (
                                <div key={conn.id} className="p-3 border rounded-lg flex justify-between items-center">
                                    <div>
                                        <p className="font-semibold">{conn.bankName}</p>
                                        <p className="text-sm text-muted-foreground">Cuenta: {conn.accountNumber}</p>
                                        {conn.lastSync ? (
                                            <p className="text-xs text-muted-foreground mt-1 flex items-center">
                                                <Clock className="h-3 w-3 mr-1" /> Última sincronización: {formatDate(conn.lastSync)}
                                            </p>
                                        ) : null}
                                    </div>
                                </div>
                            ))}

                            <form onSubmit={handleConnect} className="mt-4 pt-4 border-t space-y-3">
                                <p className="text-sm font-medium">Agregar conexión (Fintoc)</p>
                                <Input placeholder="Nombre del banco" value={bankName} onChange={e => setBankName(e.target.value)} required />
                                <Input placeholder="Número de cuenta" value={accountNumber} onChange={e => setAccountNumber(e.target.value)} required />
                                <Button type="submit" className="w-full" disabled={connectBank.isPending}>
                                    Conectar banco
                                </Button>
                            </form>
                        </CardContent>
                    </Card>
                </div>

                <Card className="md:col-span-2">
                    <CardHeader>
                        <CardTitle className="text-lg">Movimientos por conciliar ({unreconciledTx.length})</CardTitle>
                    </CardHeader>
                    <CardContent>
                        {unreconciledTx.length === 0 ? (
                            <div className="text-center py-8 text-muted-foreground">
                                No hay movimientos pendientes de conciliación. Importa la cartola o sincroniza un banco
                                conectado para traer movimientos.
                            </div>
                        ) : (
                            <div className="space-y-3">
                                {unreconciledTx.map((tx: BankTransaction) => (
                                    <div key={tx.id} className="p-4 border rounded-lg space-y-3" data-testid="bank-tx">
                                        <div className="flex justify-between items-center gap-4">
                                            <div>
                                                <p className="font-medium">{tx.description}</p>
                                                <div className="flex flex-wrap gap-3 text-sm text-muted-foreground mt-1">
                                                    <span>{formatDate(tx.transactionDate)}</span>
                                                    <span>{tx.bankName}</span>
                                                    {tx.source ? (
                                                        <Badge variant="outline">{tx.source === 'IMPORT' ? 'Cartola' : 'Sincronizado'}</Badge>
                                                    ) : null}
                                                </div>
                                            </div>
                                            <div className="flex items-center gap-3">
                                                <span className={`font-semibold text-lg tabular-nums ${tx.amount > 0 ? 'text-green-600' : 'text-red-600'}`}>
                                                    {tx.amount < 0 ? '−' : ''}{formatCLP(Math.abs(tx.amount))}
                                                </span>
                                                <Button
                                                    variant="outline"
                                                    size="sm"
                                                    onClick={() => setOpenMatches(openMatches === tx.id ? null : tx.id)}
                                                >
                                                    <Lightbulb className="mr-1 h-4 w-4" />
                                                    Sugerencias
                                                </Button>
                                                <Button
                                                    variant="outline"
                                                    size="icon"
                                                    className="text-green-600 hover:text-green-700 hover:bg-green-50"
                                                    title="Conciliar sin asiento"
                                                    aria-label="Conciliar sin asiento"
                                                    onClick={() => reconcileTransaction.mutate(tx.id)}
                                                    disabled={reconcileTransaction.isPending}
                                                >
                                                    <CheckCircle2 className="h-5 w-5" />
                                                </Button>
                                                <Button
                                                    variant="outline"
                                                    size="icon"
                                                    className="text-red-600 hover:text-red-700 hover:bg-red-50"
                                                    title="Ignorar movimiento"
                                                    aria-label="Ignorar movimiento"
                                                    onClick={() => ignoreTransaction.mutate(tx.id)}
                                                    disabled={ignoreTransaction.isPending}
                                                >
                                                    <XCircle className="h-5 w-5" />
                                                </Button>
                                            </div>
                                        </div>
                                        {openMatches === tx.id ? (
                                            <MatchSuggestions tx={tx} onDone={() => setOpenMatches(null)} />
                                        ) : null}
                                    </div>
                                ))}
                            </div>
                        )}
                    </CardContent>
                </Card>
            </div>
        </div>
    );
}
