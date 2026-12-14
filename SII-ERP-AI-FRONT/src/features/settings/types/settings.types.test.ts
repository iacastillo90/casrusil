import { describe, expect, it } from 'vitest';
import { companyProfileSchema, inviteUserSchema } from './settings.types';

// D6: comprueba que los schemas siguen validando igual con zod 4
// (mensajes en español, campos opcionales y descarte de claves extra).
const valido = {
    name: 'Comercial Prueba SpA',
    rut: '76.123.456-0',
    address: 'Av. Siempre Viva 123',
    email: 'contacto@prueba.cl',
    phone: '+56912345678',
    website: '',
    giro: 'Comercio',
    acteco: '471000',
    comuna: 'Santiago',
};

describe('companyProfileSchema (zod 4)', () => {
    it('acepta un perfil completo y descarta las claves que no valida', () => {
        const r = companyProfileSchema.safeParse({ ...valido, isProfileComplete: true, logoUrl: 'x' });
        expect(r.success).toBe(true);
        expect(r.success && Object.keys(r.data)).not.toContain('isProfileComplete');
    });

    it('acepta el sitio web vacío o una URL, y rechaza texto suelto con su mensaje', () => {
        expect(companyProfileSchema.safeParse({ ...valido, website: 'https://prueba.cl' }).success).toBe(true);
        const r = companyProfileSchema.safeParse({ ...valido, website: 'no es url' });
        expect(r.success).toBe(false);
        expect(r.error?.issues.map((i) => i.message)).toContain('URL inválida');
    });

    it('devuelve los mensajes en español en email, acteco y RUT', () => {
        const r = companyProfileSchema.safeParse({ ...valido, email: 'x', acteco: '12', rut: '1-1' });
        expect(r.success).toBe(false);
        const mensajes = r.error?.issues.map((i) => i.message) ?? [];
        expect(mensajes).toContain('Email inválido');
        expect(mensajes).toContain('El código de actividad (acteco) tiene 6 dígitos');
        expect(mensajes).toContain('RUT inválido (ej: 76.123.456-K)');
    });
});

describe('inviteUserSchema (zod 4)', () => {
    it('valida el rol con el enum y deja el nombre opcional', () => {
        expect(inviteUserSchema.safeParse({ email: 'a@b.cl', role: 'ACCOUNTANT' }).success).toBe(true);
        expect(inviteUserSchema.safeParse({ email: 'a@b.cl', role: 'OWNER' }).success).toBe(false);
    });
});
