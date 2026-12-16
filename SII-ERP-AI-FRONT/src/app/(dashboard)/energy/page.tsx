import { Zap } from 'lucide-react';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';

/**
 * El monitoreo de estaciones de carga (OCPP) no está habilitado en esta versión: el backend no
 * expone métricas ni alertas en tiempo real. Antes esta página llamaba a rutas que no existen y
 * mostraba ceros como si fueran datos. Los reportes de energía siguen en /api/v1/energy/reports.
 */
export default function EnergyPage() {
    return (
        <div className="space-y-6">
            <div>
                <h1 className="text-3xl font-bold tracking-tight">Monitoreo de Energía</h1>
                <p className="text-muted-foreground">Estaciones de carga y consumo eléctrico.</p>
            </div>
            <Card>
                <CardHeader>
                    <CardTitle className="flex items-center gap-2">
                        <Zap className="h-5 w-5 text-muted-foreground" />
                        Módulo no habilitado
                    </CardTitle>
                    <CardDescription>
                        El monitoreo en línea de estaciones de carga no está activo en esta versión.
                    </CardDescription>
                </CardHeader>
                <CardContent className="text-sm text-muted-foreground">
                    Cuando se active la conexión con las estaciones (protocolo OCPP), aquí se verán las
                    estaciones, el consumo y las alertas. Para habilitarlo, contacta al administrador de la plataforma.
                </CardContent>
            </Card>
        </div>
    );
}
