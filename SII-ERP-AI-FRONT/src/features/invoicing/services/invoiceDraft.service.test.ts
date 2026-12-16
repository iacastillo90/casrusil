import { describe, expect, it } from 'vitest';
import { draftTotals } from './invoiceDraft.service';

describe('draftTotals', () => {
    it('calcula neto, IVA 19 % y total redondeados al peso como el backend', () => {
        const totals = draftTotals([
            { description: 'Servicio', quantity: 3, unitPrice: 10000 },
            { description: 'Insumo', quantity: 1.5, unitPrice: 333 },
        ]);
        expect(totals).toEqual({ net: 30500, tax: 5795, total: 36295 });
    });

    it('ignora valores vacíos mientras se edita', () => {
        expect(draftTotals([{ description: '', quantity: NaN, unitPrice: 1000 }])).toEqual({ net: 0, tax: 0, total: 0 });
    });
});
