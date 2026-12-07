'use client';

import { useEffect, useRef } from 'react';

import { api } from '@/lib/api';
import { useAuthStore } from '@/features/auth/stores/auth.store';
import type { Company, UserRole } from '@/features/auth/types/auth.types';

/** Respuesta de `GET /auth/me` (AuthController.me / MeResponse). */
interface MeResponse {
    id: string;
    email?: string;
    name?: string;
    role?: UserRole;
    companyId?: string;
    companies?: Array<{ id: string; name?: string; rut?: string }>;
}

/**
 * Valida la sesión al montar el dashboard y reconstruye la identidad.
 *
 * <p>
 * La cookie de sesión es httpOnly, así que el front no puede leer el JWT. La
 * validez se comprueba con `GET /auth/me`, que responde para TODOS los roles
 * (antes se usaba `/company/profile`, que es solo ADMIN, y el 403 expulsaba a
 * cualquier otro rol: issue #41).
 * </p>
 *
 * <p>
 * Solo un 401 expira la sesión, y eso lo hace el interceptor de `lib/axios.ts`
 * (marca `sessionExpired`, borra la cookie y lleva a /login con el aviso). Un
 * 403, un 429 o un error de red NO cierran la sesión: se conserva la identidad
 * del store persistido.
 * </p>
 */
export function SessionGuard() {
    const validated = useRef(false);

    useEffect(() => {
        // Se valida SIEMPRE una vez por montaje, aunque el store diga que no
        // hay sesión: la cookie httpOnly puede seguir viva con el localStorage
        // borrado, y sin esta llamada el menú quedaba en "Inicia sesión para
        // ver tu menú" (F21). Si la cookie no sirve, el 401 lo resuelve el
        // interceptor de lib/axios.ts.
        if (validated.current) {
            return;
        }
        validated.current = true;

        // Sin "cancelled": el resultado va al store global y debe aplicarse
        // aunque React (StrictMode en dev) desmonte y vuelva a montar.
        api.get<MeResponse>('/auth/me')
            .then(({ data }) => {
                if (!data?.id) return;
                const current = useAuthStore.getState();
                const companies: Company[] = (data.companies ?? []).map((company) => ({
                    id: company.id,
                    rut: company.rut ?? '',
                    razonSocial: company.name ?? '',
                }));
                current.setAuth(
                    {
                        id: data.id,
                        email: data.email ?? current.user?.email ?? '',
                        name: data.name ?? current.user?.name ?? '',
                        role: data.role ?? current.user?.role ?? 'USER',
                    },
                    current.token ?? '',
                    data.companyId ?? current.companyId ?? undefined,
                    companies.length > 0 ? companies : current.companies,
                );
            })
            // 401 → lo resuelve el interceptor. Cualquier otro error no es
            // prueba de sesión vencida y se ignora (se conserva el store).
            .catch(() => undefined)
            .finally(() => useAuthStore.getState().setIdentityChecked(true));
    }, []);

    return null;
}

export default SessionGuard;
