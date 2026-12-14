import { describe, expect, it } from 'vitest';
import { computeInvoiceTotals, deduceTipoDte, toCreateInvoiceRequest } from './invoice.service';

// D12: mismos montos que el backend (InvoiceDraft.fromQuote) para el borrador de una cotización.
describe('factura desde cotización (D12)', () => {
    const lines = [
        { description: 'Instalación eléctrica', quantity: 2, unitPrice: 150000 },
        { description: 'Capacitación', quantity: 1, unitPrice: 80000, exento: true },
    ];

    it('IVA solo sobre el neto afecto; lo exento va aparte', () => {
        expect(computeInvoiceTotals(lines, 33)).toEqual({ neto: 300000, exento: 80000, iva: 57000, total: 437000 });
    });

    it('en una factura 34 todo es exento y no hay IVA', () => {
        expect(computeInvoiceTotals(lines, 34)).toEqual({ neto: 0, exento: 380000, iva: 0, total: 380000 });
    });

    it('sin líneas exentas se comporta como antes', () => {
        expect(computeInvoiceTotals([lines[0]])).toEqual({ neto: 300000, exento: 0, iva: 57000, total: 357000 });
    });

    it('el DTE es 34 solo si todas las líneas son exentas', () => {
        expect(deduceTipoDte(lines)).toBe(33);
        expect(deduceTipoDte([{ exento: true }, { exento: true }])).toBe(34);
        expect(deduceTipoDte([])).toBe(33);
    });

    it('el request lleva draftId, precios netos sin reconvertir y las líneas exentas marcadas', () => {
        const request = toCreateInvoiceRequest({
            tipoDte: 33,
            rutEmisor: '77.777.777-7',
            razonSocialEmisor: 'Empresa SpA',
            rutReceptor: '76.987.654-3',
            razonSocialReceptor: 'Cliente SpA',
            fechaEmision: '2026-12-14',
            lines,
            draftId: 'b1f6c1d2-0000-4000-8000-000000000001',
        });
        expect(request.draftId).toBe('b1f6c1d2-0000-4000-8000-000000000001');
        expect(request.lines.map((l) => l.unitPrice)).toEqual([150000, 80000]);
        expect(request.lines[1].exento).toBe(true);
        expect(request.lines[0].exento).toBeUndefined();
        expect([request.montoNeto, request.montoIva, request.montoTotal]).toEqual([300000, 57000, 437000]);
    });
});
