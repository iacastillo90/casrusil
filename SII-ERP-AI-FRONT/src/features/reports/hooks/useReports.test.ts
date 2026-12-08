import { describe, expect, it, vi } from 'vitest';

vi.mock('@/lib/axios', () => ({ default: { get: vi.fn() } }));
vi.mock('@/features/accounting/services/accounting.service', () => ({ accountingService: {} }));

import { counterpartOf, toReportItem } from './useReports';

describe('libro de compras y ventas: contraparte', () => {
    it('en una compra la contraparte es el emisor, no la propia empresa', () => {
        const compra = {
            folio: 5001,
            date: '2026-12-01',
            issuerRut: '79444444-7',
            receiverRut: '76111111-6',
            businessName: 'Proveedor Sur SA',
            totalAmount: 1_428_000,
            transactionType: 'PURCHASE' as const,
        };
        expect(counterpartOf(compra)).toEqual({ rut: '79444444-7', name: 'Proveedor Sur SA' });
        const item = toReportItem(compra);
        expect(item.description).toBe('Compra folio #5001 — 79444444-7 Proveedor Sur SA');
        expect(item.description).not.toContain('76111111-6');
        expect(item.amount).toBe(1_428_000);
    });

    it('en una venta la contraparte es el receptor', () => {
        const venta = {
            folio: 101,
            date: '2026-12-01',
            issuerRut: '76111111-6',
            receiverRut: '78333333-3',
            businessName: 'Cliente Uno Ltda',
            totalAmount: 1_190_000,
            transactionType: 'SALE' as const,
        };
        expect(toReportItem(venta).description).toBe('Venta folio #101 — 78333333-3 Cliente Uno Ltda');
    });
});
