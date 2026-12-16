import { describe, expect, it } from 'vitest';
import { payslipTitle, sortPayslips, type Payslip } from './employee.service';

const slip = (id: number, period: string | null): Payslip => ({
    id, period, baseSalary: 0, taxableIncome: 0, nonTaxableIncome: 0, totalDiscounts: 0, netSalary: 0,
});

describe('liquidaciones propias', () => {
    it('nombra la liquidación por su mes', () => {
        expect(payslipTitle(slip(7, '2026-11'))).toBe('Noviembre 2026');
        expect(payslipTitle(slip(7, null))).toBe('Liquidación N° 7');
        expect(payslipTitle(slip(7, '2026-13'))).toBe('Liquidación N° 7');
    });

    it('ordena de la más reciente a la más antigua', () => {
        const sorted = sortPayslips([slip(1, '2026-09'), slip(2, '2026-11'), slip(3, '2025-12')]);
        expect(sorted.map((p) => p.period)).toEqual(['2026-11', '2026-09', '2025-12']);
    });
});
