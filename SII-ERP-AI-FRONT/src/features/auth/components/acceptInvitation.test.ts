import { describe, expect, it } from 'vitest';
import { acceptInvitationSchema } from './AcceptInvitationForm';

describe('acceptInvitationSchema', () => {
    it('acepta nombre y contraseñas iguales de 8 o más caracteres', () => {
        expect(acceptInvitationSchema.safeParse({
            fullName: 'Ana Pérez', password: 'Clave-segura-1', confirmPassword: 'Clave-segura-1',
        }).success).toBe(true);
    });

    it('rechaza contraseñas cortas o distintas, como el backend', () => {
        const corta = acceptInvitationSchema.safeParse({ fullName: 'Ana', password: 'corta', confirmPassword: 'corta' });
        expect(corta.success).toBe(false);
        const distinta = acceptInvitationSchema.safeParse({
            fullName: 'Ana', password: 'Clave-segura-1', confirmPassword: 'Clave-segura-2',
        });
        expect(distinta.success).toBe(false);
        expect(distinta.error?.issues[0].path).toEqual(['confirmPassword']);
    });
});
