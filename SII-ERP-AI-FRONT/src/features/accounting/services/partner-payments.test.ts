import { describe, expect, it } from 'vitest';
import { payableInvoices, type LedgerInvoiceDto, type PartnerMovement } from './partner-payments';

const movement = (description: string, amount: number, partnerType = 'CUSTOMER'): PartnerMovement => ({
    id: description,
    date: '2026-12-08',
    description,
    amount,
    balanceAfter: 0,
    status: amount > 0 ? 'AL DIA' : 'ABONO',
    partnerType,
    dueDate: null,
});

const invoice = (overrides: Partial<LedgerInvoiceDto>): LedgerInvoiceDto => ({
    id: 'id-1',
    folio: 100,
    date: '2026-12-01',
    totalAmount: 119000,
    status: 'PENDING',
    transactionType: 'SALE',
    issuerRut: '76111111-6',
    receiverRut: '78333333-3',
    ...overrides,
});

describe('payableInvoices', () => {
    it('descuenta los pagos registrados contra el folio', () => {
        const rows = payableInvoices(
            '78333333-3',
            'CUSTOMER',
            [invoice({})],
            [
                movement('Factura Electrónica #100', 119000),
                movement('Cobro factura N° 100 — Cliente', -19000),
            ]
        );
        expect(rows).toHaveLength(1);
        expect(rows[0].pendingBalance).toBe(100000);
        expect(rows[0].status).toBe('PENDING');
    });

    it('omite facturas sin asiento, de otra contraparte o del otro libro', () => {
        const rows = payableInvoices(
            '78.333.333-3',
            'CUSTOMER',
            [
                invoice({ id: 'sin-asiento', folio: 200 }),
                invoice({ id: 'otro-cliente', folio: 100, receiverRut: '79444444-7' }),
                invoice({ id: 'compra', folio: 100, transactionType: 'PURCHASE', issuerRut: '78333333-3' }),
                invoice({ id: 'ok', folio: 100 }),
            ],
            [movement('Factura Electrónica #100', 119000)]
        );
        expect(rows.map((row) => row.id)).toEqual(['ok']);
    });

    it('una factura pagada en su totalidad queda con saldo 0', () => {
        const rows = payableInvoices(
            '79444444-7',
            'SUPPLIER',
            [invoice({ transactionType: 'PURCHASE', issuerRut: '79444444-7', totalAmount: 59500 })],
            [
                movement('Factura Electrónica #100', 59500, 'SUPPLIER'),
                movement('Pago factura N° 100 — Proveedor', -59500, 'SUPPLIER'),
            ]
        );
        expect(rows[0].pendingBalance).toBe(0);
        expect(rows[0].status).toBe('PAID');
    });
});
