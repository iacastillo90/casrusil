import { afterEach, describe, expect, it, vi } from 'vitest';
import type { ReactNode } from 'react';
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { endOfMonth, format, startOfMonth } from 'date-fns';
import { SmartPeriodSelector } from '../SmartPeriodSelector';
import { lastMonths } from '@/lib/periods';

// El Select de Radix no abre su lista en jsdom: se reemplaza por un <select> nativo que
// renderiza los mismos SelectItem (con sus keys) y propaga onValueChange.
vi.mock('@/components/ui/select', () => ({
    Select: ({ value, onValueChange, children }: { value: string; onValueChange: (v: string) => void; children: ReactNode }) => (
        <select aria-label="mes" value={value} onChange={(e) => onValueChange(e.target.value)}>
            {children}
        </select>
    ),
    SelectTrigger: () => null,
    SelectValue: () => null,
    SelectContent: ({ children }: { children: ReactNode }) => <>{children}</>,
    SelectItem: ({ value, children }: { value: string; children: ReactNode }) => <option value={value}>{children}</option>,
}));

afterEach(() => {
    cleanup();
    vi.useRealTimers();
    vi.restoreAllMocks();
});

/** Días que antes repetían un mes (clave duplicada "2026-03" en la E2E del 29-nov). */
const DIAS_LIMITE: Array<[string, Date]> = [
    ['29 nov 2026', new Date(2026, 10, 29, 12)],
    ['30 nov 2026', new Date(2026, 10, 30, 12)],
    ['31 dic 2026', new Date(2026, 11, 31, 12)],
    ['31 ene 2026', new Date(2026, 0, 31, 12)],
    ['31 mar 2026', new Date(2026, 2, 31, 12)],
    ['31 may 2026', new Date(2026, 4, 31, 12)],
    ['31 ago 2026', new Date(2026, 7, 31, 12)],
    ['30 abr 2026', new Date(2026, 3, 30, 12)],
    ['29 feb 2028 (bisiesto)', new Date(2028, 1, 29, 12)],
    ['15 jun 2026 (día normal)', new Date(2026, 5, 15, 12)],
];

/** Los N meses anteriores esperados, calculados sin Date#setMonth. */
function mesesEsperados(today: Date, n: number): string[] {
    const out: string[] = [];
    let y = today.getFullYear();
    let m = today.getMonth() + 1;
    for (let i = 0; i < n; i++) {
        out.push(`${y}-${String(m).padStart(2, '0')}`);
        m -= 1;
        if (m === 0) {
            m = 12;
            y -= 1;
        }
    }
    return out;
}

describe('SmartPeriodSelector: últimos 12 meses', () => {
    it.each(DIAS_LIMITE)('el %s muestra 12 meses distintos, consecutivos y sin clave repetida', (_, today) => {
        vi.useFakeTimers({ toFake: ['Date'] });
        vi.setSystemTime(today);
        const consoleError = vi.spyOn(console, 'error').mockImplementation(() => {});
        const onChange = vi.fn();

        render(
            <SmartPeriodSelector
                value={{ from: startOfMonth(today), to: endOfMonth(today), mode: 'MONTH' }}
                onChange={onChange}
            />,
        );
        const options = screen.getAllByRole('option') as HTMLOptionElement[];
        expect(options).toHaveLength(12);

        // Lo que ve el usuario (value de cada opción) y lo que recibe al elegirla.
        const valores = options.map((o) => o.value);
        const elegidos = valores.map((v) => {
            fireEvent.change(screen.getByRole('combobox'), { target: { value: v } });
            return format(onChange.mock.calls.at(-1)?.[0].from, 'yyyy-MM');
        });

        expect(valores).toEqual(mesesEsperados(today, 12));
        expect(elegidos).toEqual(mesesEsperados(today, 12));
        expect(new Set(elegidos).size).toBe(12);
        const duplicateKey = consoleError.mock.calls.some((args) => String(args[0]).includes('same key'));
        expect(duplicateKey, 'React avisó de una key repetida').toBe(false);
    });
});

describe('lastMonths', () => {
    it.each(DIAS_LIMITE)('con el reloj en %s devuelve N meses consecutivos sin repetir', (_, today) => {
        vi.useFakeTimers({ toFake: ['Date'] });
        vi.setSystemTime(today);
        for (const n of [1, 12, 24]) {
            const result = lastMonths(n).map((d) => format(d, 'yyyy-MM'));
            expect(result).toEqual(mesesEsperados(today, n));
            expect(new Set(result).size).toBe(n);
        }
    });

    it('el 29 nov 2026 incluye febrero y un solo marzo (el caso de la E2E)', () => {
        const result = lastMonths(12, new Date(2026, 10, 29)).map((d) => format(d, 'yyyy-MM'));
        expect(result).toContain('2026-02');
        expect(result.filter((k) => k === '2026-03')).toHaveLength(1);
    });
});
