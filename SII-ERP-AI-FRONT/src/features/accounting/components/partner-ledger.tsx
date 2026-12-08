'use client';

import { Truck, Users } from 'lucide-react';
import { useQuery } from '@tanstack/react-query';
import api from '@/lib/axios';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table';
import { formatCLP, formatDate, formatRut } from '@/lib/formatters';
import { EmptyState, ErrorState, TableSkeleton } from './DataStates';
import { PartnerSummary, splitPartnersBySide } from '../utils/partner-side';

export type { PartnerSummary } from '../utils/partner-side';

async function fetchPartnerSummaries(): Promise<PartnerSummary[]> {
    const { data } = await api.get<PartnerSummary[]>('/accounting/ledger/partners');
    return data ?? [];
}

interface PartnerTableProps {
    title: string;
    icon: typeof Users;
    counterpartLabel: string;
    debtLabel: string;
    emptyTitle: string;
    emptyDescription: string;
    partners: PartnerSummary[];
    isLoading: boolean;
}

function PartnerTable({
    title,
    icon: Icon,
    counterpartLabel,
    debtLabel,
    emptyTitle,
    emptyDescription,
    partners,
    isLoading,
}: PartnerTableProps) {
    return (
        <Card>
            <CardHeader>
                <CardTitle className="flex items-center gap-2 text-base font-semibold">
                    <Icon aria-hidden="true" className="h-5 w-5 text-muted-foreground" />
                    {title}
                </CardTitle>
            </CardHeader>
            <CardContent className="p-0">
                {isLoading ? (
                    <TableSkeleton rows={4} cols={7} className="px-6 pb-6" />
                ) : partners.length === 0 ? (
                    <EmptyState title={emptyTitle} description={emptyDescription} />
                ) : (
                    <div className="overflow-x-auto">
                        <Table>
                            <TableHeader>
                                <TableRow>
                                    <TableHead>RUT</TableHead>
                                    <TableHead>{counterpartLabel}</TableHead>
                                    <TableHead className="text-right">{debtLabel}</TableHead>
                                    <TableHead className="text-right">Vencido</TableHead>
                                    <TableHead className="text-right">Documentos</TableHead>
                                    <TableHead>Próximo vencimiento</TableHead>
                                    <TableHead>Último movimiento</TableHead>
                                </TableRow>
                            </TableHeader>
                            <TableBody>
                                {partners.map((partner) => (
                                    <TableRow key={`${partner.partnerType}-${partner.rut}`}>
                                        <TableCell className="font-mono text-xs">
                                            {formatRut(partner.rut)}
                                        </TableCell>
                                        <TableCell className="font-medium">{partner.name}</TableCell>
                                        <TableCell className="text-right font-mono tabular-nums">
                                            {formatCLP(partner.totalDebt)}
                                        </TableCell>
                                        <TableCell
                                            className={`text-right font-mono tabular-nums ${
                                                partner.overdueDebt > 0 ? 'text-destructive' : ''
                                            }`}
                                        >
                                            {formatCLP(partner.overdueDebt)}
                                        </TableCell>
                                        <TableCell className="text-right font-mono tabular-nums">
                                            {partner.pendingInvoices}
                                        </TableCell>
                                        <TableCell>
                                            {partner.nextDueDate ? formatDate(partner.nextDueDate) : '—'}
                                        </TableCell>
                                        <TableCell className="text-muted-foreground">
                                            {formatDate(partner.lastMovement)}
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

/**
 * Cuentas corrientes calculadas desde los asientos. Un RUT es cliente o proveedor
 * según la cuenta en que tiene saldo (Clientes 1105xx o Proveedores 2101xx), no
 * por existir: el backend lo informa en `partnerType` y así se separan las tablas.
 */
export function PartnerLedger() {
    const { data: partners = [], isLoading, error, refetch, isFetching } = useQuery({
        queryKey: ['partner-ledger'],
        queryFn: fetchPartnerSummaries,
    });

    if (error) {
        return (
            <ErrorState
                title="No se pudieron cargar las cuentas corrientes"
                message={error instanceof Error ? error.message : 'Error desconocido'}
                onRetry={() => refetch()}
                retrying={isFetching}
            />
        );
    }

    const { customers, suppliers } = splitPartnersBySide(partners);

    return (
        <div className="space-y-6">
            <PartnerTable
                title="Clientes con saldo por cobrar"
                icon={Users}
                counterpartLabel="Cliente"
                debtLabel="Por cobrar"
                emptyTitle="No hay clientes con saldo"
                emptyDescription="Aparecen cuando un asiento deja saldo en Clientes (1105) con el RUT de la contraparte."
                partners={customers}
                isLoading={isLoading}
            />
            <PartnerTable
                title="Proveedores con saldo por pagar"
                icon={Truck}
                counterpartLabel="Proveedor"
                debtLabel="Por pagar"
                emptyTitle="No hay proveedores con saldo"
                emptyDescription="Aparecen cuando un asiento deja saldo en Proveedores (2101) con el RUT de la contraparte."
                partners={suppliers}
                isLoading={isLoading}
            />
        </div>
    );
}

export default PartnerLedger;
