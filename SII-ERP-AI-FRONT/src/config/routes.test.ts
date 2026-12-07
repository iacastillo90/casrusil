import { describe, expect, it } from 'vitest';
import { canAccessPath, rolesForPath } from './routes';
import { formatPpmPercent, parsePpmPercent } from '@/features/accounting/hooks/useTaxProfile';

describe('rolesForPath / canAccessPath (F24)', () => {
    it('usa los roles del menú', () => {
        expect(rolesForPath('/banking')).toEqual(['ADMIN', 'TREASURER']);
        expect(canAccessPath('/banking', 'ACCOUNTANT')).toBe(false);
        expect(canAccessPath('/treasury', 'ACCOUNTANT')).toBe(true);
    });

    it('la regla más específica gana', () => {
        expect(canAccessPath('/banking/reconciliation', 'TREASURER')).toBe(true);
        expect(canAccessPath('/sii/audit', 'AUDITOR')).toBe(true);
        expect(canAccessPath('/sii', 'AUDITOR')).toBe(false);
    });

    it('las subrutas heredan del padre', () => {
        expect(canAccessPath('/invoices/abc-123', 'SALES')).toBe(true);
        expect(canAccessPath('/settings/company', 'ACCOUNTANT')).toBe(false);
        expect(canAccessPath('/accounting/tax-profile', 'SALES')).toBe(false);
        expect(canAccessPath('/accounting/tax-profile', 'ACCOUNTANT')).toBe(true);
    });

    it('sin rol no hay acceso a rutas restringidas; rutas sin regla quedan abiertas', () => {
        expect(canAccessPath('/accounting/ledger', undefined)).toBe(false);
        expect(rolesForPath('/ruta-sin-regla')).toBeNull();
        expect(canAccessPath('/dashboard', 'USER')).toBe(true);
    });
});

describe('tasa PPM del perfil tributario', () => {
    it('convierte porcentaje a fracción', () => {
        expect(parsePpmPercent('0,25')).toBe(0.0025);
        expect(parsePpmPercent('0.25%')).toBe(0.0025);
        expect(parsePpmPercent('')).toBe(0);
        expect(parsePpmPercent('abc')).toBeNull();
        expect(parsePpmPercent('100')).toBeNull();
    });

    it('muestra la fracción como porcentaje con coma', () => {
        expect(formatPpmPercent(0.0025)).toBe('0,25');
        expect(formatPpmPercent(0.01)).toBe('1');
    });
});
