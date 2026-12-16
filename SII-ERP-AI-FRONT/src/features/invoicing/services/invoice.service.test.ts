import { describe, expect, it } from 'vitest';
import { buildIssueInvoiceRequest, localIsoDate, normalizeRut } from './invoice.service';

describe('buildIssueInvoiceRequest', () => {
    it('arma la factura con montos al peso, IVA 19 % y el borrador', () => {
        const req = buildIssueInvoiceRequest({
            type: 'FACTURA',
            clientRut: '76.086.428-k',
            clientName: ' Cliente SpA ',
            lines: [
                { description: 'Asesoría', quantity: 3, unitPrice: 33333.33 },
                { description: 'Viático', quantity: 1, unitPrice: 15000 },
            ],
        }, new Date(2026, 11, 15, 23, 30), 'draft-1');

        expect(req.tipoDte).toBe(33);
        expect(req.rutReceptor).toBe('76086428-K');
        expect(req.razonSocialReceptor).toBe('Cliente SpA');
        expect(req.fechaEmision).toBe('2026-12-15');
        expect(req.lines.map((l) => l.totalAmount)).toEqual([100000, 15000]);
        expect(req.montoNeto).toBe(115000);
        expect(req.montoIva).toBe(21850);
        expect(req.montoTotal).toBe(136850);
        expect(req.draftId).toBe('draft-1');
        expect(req).not.toHaveProperty('folio');
    });

    it('la boleta sin RUT va sin receptor ni borrador', () => {
        const req = buildIssueInvoiceRequest({
            type: 'BOLETA', clientRut: '', lines: [{ description: 'Café', quantity: 2, unitPrice: 1500 }],
        }, new Date(2026, 0, 2));
        expect(req.tipoDte).toBe(39);
        expect(req.rutReceptor).toBeUndefined();
        expect(req).not.toHaveProperty('draftId');
        expect(req.fechaEmision).toBe('2026-01-02');
    });
});

describe('utilidades', () => {
    it('normaliza el RUT y la fecha local', () => {
        expect(normalizeRut(' 12.345.678-k ')).toBe('12345678-K');
        expect(localIsoDate(new Date(2026, 8, 9))).toBe('2026-09-09');
    });
});
