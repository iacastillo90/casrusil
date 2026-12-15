import type { Invoice } from '@/features/invoicing/types/invoice.types';

/**
 * F44 (auditoría v7): los documentos más recientes primero, por fecha de emisión y,
 * en la misma fecha, por folio. El backend no garantiza el orden de `/invoices`
 * (salían las compras del 01-12 antes que las ventas del 14-12).
 */
export function selectRecentInvoices(invoices: Invoice[] | undefined, limit = 5): Invoice[] {
    return [...(invoices ?? [])]
        .sort((a, b) => {
            const byDate = (b.issueDate ?? '').localeCompare(a.issueDate ?? '');
            return byDate !== 0 ? byDate : (b.folio ?? 0) - (a.folio ?? 0);
        })
        .slice(0, limit);
}

/**
 * F44: la otra parte del documento, como en la lista de facturas (`InvoiceTable`):
 * el proveedor en una compra, el cliente en una venta. `recipientName` en una compra
 * es la propia empresa.
 */
export function recentInvoiceCounterparty(invoice: Invoice, formatRut: (rut: string) => string): string {
    const name = (invoice.counterpartyName ?? '').trim();
    if (name) return name;
    return invoice.counterpartyRut ? formatRut(invoice.counterpartyRut) : '—';
}

export function recentInvoiceKind(invoice: Invoice): string {
    return invoice.transactionType === 'PURCHASE' ? 'Compra' : 'Venta';
}
