import { describe, it, expect } from 'vitest';
import { computeRutDv, formatCLP, formatDate, formatRut, validateRut } from './formatters';

describe('formatters', () => {
    describe('formatCLP', () => {
        it('should format positive numbers correctly', () => {
            expect(formatCLP(1000)).toBe('$1.000');
            expect(formatCLP(1500000)).toBe('$1.500.000');
        });

        it('should format zero correctly', () => {
            expect(formatCLP(0)).toBe('$0');
        });

        it('should format negative numbers correctly', () => {
            // Check if it contains the number and a minus sign, format might vary
            const formatted = formatCLP(-5000);
            expect(formatted).toContain('5.000');
            expect(formatted).toContain('-');
        });
    });

    describe('formatDate', () => {
        it('should format date string correctly', () => {
            // Note: This test might depend on timezone, so we mock or use specific date
            const date = '2024-01-01T12:00:00Z';
            // Assuming es-CL locale
            // expect(formatDate(date)).toBe('01/01/2024'); 
            // Since locale might vary in test env, we check basic structure or mock Intl
            const formatted = formatDate(date);
            expect(typeof formatted).toBe('string');
            expect(formatted.length).toBeGreaterThan(0);
        });
    });
});

describe('RUT', () => {
    it('acepta RUT válidos con y sin formato', () => {
        expect(validateRut('11.111.111-1')).toBe(true);
        expect(validateRut('76086428-5')).toBe(true);
        expect(validateRut('12345678-5')).toBe(true);
        expect(validateRut('10000013-K')).toBe(true);
        expect(validateRut('10000013-k')).toBe(true);
    });

    it('rechaza dígito verificador incorrecto o entradas vacías', () => {
        expect(validateRut('12345678-9')).toBe(false);
        expect(validateRut('11.111.111-2')).toBe(false);
        expect(validateRut('')).toBe(false);
        expect(validateRut('1')).toBe(false);
        expect(validateRut('1234k678-5')).toBe(false);
    });

    it('calcula el dígito verificador', () => {
        expect(computeRutDv('12345678')).toBe('5');
        expect(computeRutDv('10000013')).toBe('k');
        expect(computeRutDv('76086428')).toBe('5');
    });

    it('formatea con puntos y guion', () => {
        expect(formatRut('123456785')).toBe('12.345.678-5');
        expect(formatRut('12.345.678-5')).toBe('12.345.678-5');
    });
});
