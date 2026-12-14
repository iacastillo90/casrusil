import { Award } from 'lucide-react';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { EmptyState } from '@/features/accounting/components/DataStates';

/**
 * Simulador CORFO (B18 / decisión del dueño, 2026-12-14): no hay una fuente oficial
 * del programa, así que se muestra como "no disponible", sin niveles, umbrales ni
 * porcentajes. No consulta el backend. Se retoma cuando exista el documento del programa.
 */
export const CorfoSimulatorPanel = () => (
    <Card data-testid="corfo-no-disponible">
        <CardHeader>
            <CardTitle className="flex items-center">
                <Award className="mr-2 h-5 w-5" aria-hidden="true" />
                Simulador de beneficios CORFO
            </CardTitle>
        </CardHeader>
        <CardContent>
            <EmptyState
                title="No disponible"
                description="Todavía no contamos con el documento oficial del programa CORFO. Sin esa fuente no se estima ningún beneficio, nivel ni tasa."
            />
        </CardContent>
    </Card>
);
