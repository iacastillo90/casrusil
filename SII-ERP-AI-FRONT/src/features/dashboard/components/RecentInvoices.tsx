'use client';

import { useEffect, useState } from 'react';
import Link from 'next/link';
import { ArrowRight, FileText } from 'lucide-react';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { Button } from '@/components/ui/button';
import { InvoiceStatusBadges } from '@/components/shared/StatusBadge';
import { CurrencyDisplay } from '@/components/shared/CurrencyDisplay';
import { APP_ROUTES } from '@/lib/constants';
import { formatDate, formatRut } from '@/lib/formatters';
import { useInvoices } from '@/features/invoicing/hooks/useInvoices';
import { Invoice } from '@/features/invoicing/types/invoice.types';
import { SkeletonLoader } from '../../../components/shared/SkeletonLoader';
import { recentInvoiceCounterparty, recentInvoiceKind, selectRecentInvoices } from '../lib/recent-invoices';

export function RecentInvoices() {
    const { data: invoices, isLoading } = useInvoices();
    const [mounted, setMounted] = useState(false);

    useEffect(() => {
        setMounted(true);
    }, []);

    const recentInvoices = selectRecentInvoices(invoices?.invoices);

    if (!mounted || isLoading) {
        return <SkeletonLoader variant="card" />;
    }

    return (
        <Card className="col-span-1">
            <CardHeader className="flex flex-row items-center justify-between">
                <CardTitle className="text-lg font-medium">Facturas Recientes</CardTitle>
                <Link href={APP_ROUTES.INVOICES}>
                    <Button variant="ghost" size="sm" className="gap-1">
                        Ver todas
                        <ArrowRight className="h-4 w-4" />
                    </Button>
                </Link>
            </CardHeader>
            <CardContent>
                {recentInvoices.length === 0 ? (
                    <div className="flex flex-col items-center justify-center py-8 text-center text-muted-foreground">
                        <FileText className="mb-2 h-8 w-8 opacity-50" />
                        <p>No hay facturas recientes</p>
                    </div>
                ) : (
                    <div className="space-y-4">
                        {recentInvoices.map((invoice: Invoice) => (
                            <div
                                key={invoice.id}
                                className="space-y-2 border-b pb-4 last:border-0 last:pb-0"
                                data-testid="factura-reciente"
                            >
                                <div className="flex items-start justify-between gap-2">
                                    <p
                                        className="min-w-0 break-words font-medium leading-snug"
                                        title={recentInvoiceCounterparty(invoice, formatRut)}
                                    >
                                        {recentInvoiceCounterparty(invoice, formatRut)}
                                    </p>
                                    <CurrencyDisplay
                                        amount={invoice.totalAmount}
                                        className="shrink-0 whitespace-nowrap font-semibold"
                                    />
                                </div>
                                <p className="text-sm text-muted-foreground">
                                    {recentInvoiceKind(invoice)} · Folio #{invoice.folio} · {formatDate(invoice.issueDate)}
                                </p>
                                <InvoiceStatusBadges invoice={invoice} className="max-w-full" />
                            </div>
                        ))}
                    </div>
                )}
            </CardContent>
        </Card>
    );
}
