import { describe, expect, it } from 'vitest';
import { cashMovementLabel, toCashEntryPayload } from './cash-movement';

describe('movimientos de caja: tipo y signo', () => {
    it('el aporte a caja chica es un traspaso desde el banco, con monto positivo', () => {
        expect(toCashEntryPayload('DESDE_BANCO', 500_000)).toEqual({ type: 'TRASPASO_BANCO', amount: 500_000 });
    });

    it('el depósito en el banco es un traspaso con monto negativo', () => {
        expect(toCashEntryPayload('HACIA_BANCO', 100_000)).toEqual({ type: 'TRASPASO_BANCO', amount: -100_000 });
    });

    it('ingreso positivo y egreso negativo', () => {
        expect(toCashEntryPayload('INGRESO', 30_000)).toEqual({ type: 'INGRESO', amount: 30_000 });
        expect(toCashEntryPayload('EGRESO', 12_500)).toEqual({ type: 'EGRESO', amount: -12_500 });
    });

    it('etiqueta del listado, incluidos los movimientos antiguos sin tipo', () => {
        expect(cashMovementLabel('TRASPASO_BANCO', 500_000)).toBe('Traspaso desde el banco');
        expect(cashMovementLabel('TRASPASO_BANCO', -1)).toBe('Depósito en el banco');
        expect(cashMovementLabel(null, 500_000)).toBe('Sin tipo (anterior)');
    });
});
