import { describe, expect, it } from 'vitest';
import type { Invoice } from '@/features/invoicing/types/invoice.types';
import { recentInvoiceCounterparty, recentInvoiceKind, selectRecentInvoices } from './recent-invoices';

const invoice = (over: Partial<Invoice>): Invoice => ({
    id: String(over.folio),
    folio: 0,
    status: 'PENDING',
    issuerRut: '',
    recipientName: 'Comercial Andes SpA',
    recipientRut: '76111111-1',
    counterpartyName: '',
    counterpartyRut: '',
    lines: [],
    netAmount: 0,
    taxAmount: 0,
    totalAmount: 0,
    issueDate: '2026-12-01',
    ...over,
});

const rut = (value: string) => `RUT ${value}`;

describe('F44: tarjeta "Facturas recientes" del panel', () => {
    it('en una compra muestra al proveedor, no a la propia empresa', () => {
        const compra = invoice({
            folio: 5001,
            transactionType: 'PURCHASE',
            counterpartyName: 'Proveedor Sur SA',
            counterpartyRut: '79444444-7',
        });
        expect(recentInvoiceCounterparty(compra, rut)).toBe('Proveedor Sur SA');
        expect(recentInvoiceKind(compra)).toBe('Compra');
    });

    it('en una venta muestra al cliente; sin nombre, su RUT; sin nada, una raya', () => {
        const venta = invoice({ folio: 101, transactionType: 'SALE', counterpartyName: 'Cliente Uno', recipientName: 'Cliente Uno' });
        expect(recentInvoiceCounterparty(venta, rut)).toBe('Cliente Uno');
        expect(recentInvoiceKind(venta)).toBe('Venta');
        expect(recentInvoiceCounterparty(invoice({ counterpartyRut: '78777777-5' }), rut)).toBe('RUT 78777777-5');
        expect(recentInvoiceCounterparty(invoice({}), rut)).toBe('—');
    });

    it('ordena por fecha de emisión (y folio) de la más reciente a la más antigua y toma 5', () => {
        const list = [
            invoice({ folio: 5001, issueDate: '2026-12-01' }),
            invoice({ folio: 5002, issueDate: '2026-12-01' }),
            invoice({ folio: 101, issueDate: '2026-12-14' }),
            invoice({ folio: 102, issueDate: '2026-12-14' }),
            invoice({ folio: 201, issueDate: '2026-12-15' }),
            invoice({ folio: 5003, issueDate: '2026-12-02' }),
        ];
        expect(selectRecentInvoices(list).map((i) => i.folio)).toEqual([201, 102, 101, 5003, 5002]);
        expect(list[0].folio).toBe(5001); // no muta la lista original
        expect(selectRecentInvoices(undefined)).toEqual([]);
    });
});
