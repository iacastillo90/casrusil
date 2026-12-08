/** Tipo de movimiento de caja del backend (`type` de POST /treasury/cash-entries). */
export type CashMovementType = 'TRASPASO_BANCO' | 'INGRESO' | 'EGRESO';

/** Opción del formulario: el traspaso tiene dos sentidos, que se distinguen por el signo. */
export type CashMovementOption = 'DESDE_BANCO' | 'HACIA_BANCO' | 'INGRESO' | 'EGRESO';

interface OptionInfo {
    label: string;
    help: string;
    type: CashMovementType;
    /** +1 entra a la caja, −1 sale. */
    sign: 1 | -1;
}

export const CASH_MOVEMENT_OPTIONS: Record<CashMovementOption, OptionInfo> = {
    DESDE_BANCO: {
        label: 'Traspaso desde el banco',
        help: 'Traspaso desde el banco: no es un ingreso. Por ejemplo, el aporte a caja chica. Asiento: Caja contra Banco; no afecta resultados ni el F29.',
        type: 'TRASPASO_BANCO',
        sign: 1,
    },
    HACIA_BANCO: {
        label: 'Depósito de caja en el banco',
        help: 'Depósito de caja en el banco: no es un gasto. Asiento: Banco contra Caja; no afecta resultados.',
        type: 'TRASPASO_BANCO',
        sign: -1,
    },
    INGRESO: {
        label: 'Ingreso',
        help: 'Entrada de dinero que no viene del banco. Queda en "Ingresos por clasificar" hasta que el contador la reclasifique.',
        type: 'INGRESO',
        sign: 1,
    },
    EGRESO: {
        label: 'Egreso',
        help: 'Salida de dinero (gasto). Queda en "Gastos por clasificar" hasta que el contador la reclasifique.',
        type: 'EGRESO',
        sign: -1,
    },
};

/** Tipo y monto con signo que espera el backend para una opción y un monto positivo. */
export function toCashEntryPayload(option: CashMovementOption, amount: number): {
    type: CashMovementType;
    amount: number;
} {
    const info = CASH_MOVEMENT_OPTIONS[option];
    return { type: info.type, amount: info.sign * Math.abs(amount) };
}

/** Texto del tipo en el listado; los movimientos antiguos no tienen tipo. */
export function cashMovementLabel(type: string | null | undefined, amount: number): string {
    if (type === 'TRASPASO_BANCO') {
        return amount >= 0 ? 'Traspaso desde el banco' : 'Depósito en el banco';
    }
    if (type === 'INGRESO') return 'Ingreso';
    if (type === 'EGRESO') return 'Egreso';
    return 'Sin tipo (anterior)';
}
