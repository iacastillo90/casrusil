import { describe, expect, it } from 'vitest';
import { ROLE_INFO, roleLabel, USER_ROLES } from './roles';

describe('roles', () => {
    it('tiene etiqueta para cada rol del backend y nada más', () => {
        expect(Object.keys(ROLE_INFO).sort()).toEqual([...USER_ROLES].sort());
        expect(USER_ROLES).not.toContain('VIEWER');
    });

    it('muestra los roles en español y trata los desconocidos como usuario básico', () => {
        expect(roleLabel('HR')).toBe('Recursos humanos');
        expect(roleLabel('VIEWER')).toBe('Usuario básico');
        expect(roleLabel(undefined)).toBe('Usuario básico');
    });
});
