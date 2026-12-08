'use client';

import { useEffect, useState, type ReactNode } from 'react';
import Link from 'next/link';
import { usePathname } from 'next/navigation';
import { Loader2, ShieldOff } from 'lucide-react';
import { Button } from '@/components/ui/button';
import { Card, CardContent } from '@/components/ui/card';
import { APP_ROUTES, canAccessPath } from '@/config/routes';
import { useAuthStore } from '@/features/auth/stores/auth.store';

/** Pantalla de acceso denegado: en español y sin "Reintentar" (no serviría). */
export function AccessDenied() {
    return (
        <Card className="mx-auto mt-10 max-w-xl" data-testid="access-denied">
            <CardContent className="flex flex-col items-center gap-3 py-10 text-center">
                <ShieldOff aria-hidden="true" className="h-10 w-10 text-muted-foreground" />
                <h1 className="text-xl font-semibold">No tienes acceso a esta sección</h1>
                <p className="max-w-md text-sm text-muted-foreground">
                    Tu rol no incluye esta parte del sistema. Si la necesitas, pídele al
                    administrador de tu empresa que revise tus permisos.
                </p>
                <Button asChild variant="outline" className="mt-2">
                    <Link href={APP_ROUTES.PROTECTED.DASHBOARD}>Volver al panel</Link>
                </Button>
            </CardContent>
        </Card>
    );
}

/**
 * Guardia de ruta por rol (F24). Usa los mismos roles del menú
 * (`config/routes.ts`). Mientras no se conoce el rol no monta la página, para
 * que no dispare consultas que responderían 403 ni muestre listas vacías que
 * parezcan reales.
 */
export function RoleGuard({ children }: { children: ReactNode }) {
    const pathname = usePathname();
    const role = useAuthStore((state) => state.user?.role);
    const identityChecked = useAuthStore((state) => state.identityChecked);
    const [mounted, setMounted] = useState(false);

    useEffect(() => setMounted(true), []);

    if (!mounted || (!role && !identityChecked)) {
        return (
            <div
                className="flex items-center justify-center gap-2 py-20 text-sm text-muted-foreground"
                role="status"
            >
                <Loader2 aria-hidden="true" className="h-4 w-4 animate-spin" />
                Verificando tu sesión…
            </div>
        );
    }

    if (!role) {
        return (
            <Card className="mx-auto mt-10 max-w-xl">
                <CardContent className="flex flex-col items-center gap-3 py-10 text-center">
                    <h1 className="text-xl font-semibold">No pudimos verificar tu sesión</h1>
                    <p className="text-sm text-muted-foreground">
                        Revisa tu conexión o vuelve a iniciar sesión.
                    </p>
                    <Button asChild variant="outline">
                        <Link href={APP_ROUTES.PUBLIC.LOGIN}>Ir a iniciar sesión</Link>
                    </Button>
                </CardContent>
            </Card>
        );
    }

    if (!canAccessPath(pathname, role)) {
        return <AccessDenied />;
    }

    return <>{children}</>;
}

export default RoleGuard;
