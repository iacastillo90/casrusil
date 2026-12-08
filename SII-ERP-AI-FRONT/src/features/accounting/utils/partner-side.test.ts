import { describe, expect, it } from 'vitest';
import { PartnerSummary, splitPartnersBySide } from './partner-side';

const partner = (rut: string, name: string, partnerType: string, totalDebt: number): PartnerSummary => ({
    rut,
    name,
    totalDebt,
    overdueDebt: 0,
    pendingInvoices: 1,
    lastMovement: '2026-12-05',
    partnerType,
    nextDueDate: '2026-12-31',
});

describe('splitPartnersBySide', () => {
    it('un RUT que solo es proveedor no aparece como cliente', () => {
        const { customers, suppliers } = splitPartnersBySide([
            partner('78333333-3', 'Cliente Uno Ltda', 'CUSTOMER', 5_212_200),
            partner('78555555-4', 'Cliente Dos SpA', 'CUSTOMER', 5_414_500),
            partner('79444444-7', 'Proveedor Sur SA', 'SUPPLIER', 4_522_000),
        ]);
        expect(customers.map((p) => p.name)).toEqual(['Cliente Uno Ltda', 'Cliente Dos SpA']);
        expect(suppliers.map((p) => p.name)).toEqual(['Proveedor Sur SA']);
    });

    it('un RUT con saldo en ambas cuentas aparece en las dos tablas', () => {
        const { customers, suppliers } = splitPartnersBySide([
            partner('76000000-0', 'Mixto SpA', 'CUSTOMER', 100),
            partner('76000000-0', 'Mixto SpA', 'SUPPLIER', 200),
        ]);
        expect(customers).toHaveLength(1);
        expect(suppliers).toHaveLength(1);
    });
});
