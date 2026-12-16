import { describe, it, expect } from 'vitest';
import { dateRangeSchema, invoiceSchema, periodSchema, registerSchema } from './validators';

describe('validators', () => {
    it('registerSchema exige RUT válido y contraseñas iguales', () => {
        const ok = registerSchema.safeParse({
            rut: '76.086.428-5', razonSocial: 'Empresa SpA', email: 'a@b.cl',
            password: '12345678', confirmPassword: '12345678',
        });
        expect(ok.success).toBe(true);

        const rutMalo = registerSchema.safeParse({
            rut: '76.086.428-1', razonSocial: 'Empresa SpA', email: 'a@b.cl',
            password: '12345678', confirmPassword: '12345678',
        });
        expect(rutMalo.success).toBe(false);

        const distintas = registerSchema.safeParse({
            rut: '76.086.428-5', razonSocial: 'Empresa SpA', email: 'a@b.cl',
            password: '12345678', confirmPassword: '87654321',
        });
        expect(distintas.success).toBe(false);
    });

    it('registerSchema pide claves de 8 a 72 caracteres, como el backend', () => {
        const base = { rut: '76.086.428-5', razonSocial: 'Empresa SpA', email: 'a@b.cl' };
        const corta = 'a'.repeat(7);
        const larga = 'a'.repeat(73);
        expect(registerSchema.safeParse({ ...base, password: corta, confirmPassword: corta }).success).toBe(false);
        expect(registerSchema.safeParse({ ...base, password: larga, confirmPassword: larga }).success).toBe(false);
        const justa = 'a'.repeat(72);
        expect(registerSchema.safeParse({ ...base, password: justa, confirmPassword: justa }).success).toBe(true);
    });

    it('invoiceSchema exige al menos una línea con precio positivo', () => {
        const base = {
            type: 33, folio: 1, issuerRut: '76086428-5', recipientRut: '12345678-5',
            recipientName: 'Cliente', issueDate: '2025-10-01',
        };
        expect(invoiceSchema.safeParse({ ...base, lines: [] }).success).toBe(false);
        expect(invoiceSchema.safeParse({
            ...base, lines: [{ description: 'x', quantity: 1, unitPrice: '0' }],
        }).success).toBe(false);
        expect(invoiceSchema.safeParse({
            ...base, lines: [{ description: 'x', quantity: 2, unitPrice: '1500' }],
        }).success).toBe(true);
    });

    it('periodSchema usa YYYYMM', () => {
        expect(periodSchema.safeParse('202510').success).toBe(true);
        expect(periodSchema.safeParse('2025-10').success).toBe(false);
    });

    it('dateRangeSchema no acepta desde mayor que hasta', () => {
        expect(dateRangeSchema.safeParse({ from: '2025-01-01', to: '2025-01-31' }).success).toBe(true);
        expect(dateRangeSchema.safeParse({ from: '2025-02-01', to: '2025-01-31' }).success).toBe(false);
    });
});
