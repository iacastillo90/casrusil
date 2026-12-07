'use client';

import { Suspense } from 'react';
import { FinancialShieldWidget } from '@/features/financial-shield/components/FinancialShieldWidget';
import { EcoScoreCard } from '@/features/sustainability/components/EcoScoreCard';
import { SalesChart } from '@/features/dashboard/components/SalesChart';
import { RecentInvoices } from '@/features/dashboard/components/RecentInvoices';
import { KPIGrid } from '@/features/dashboard/components/KPIGrid';
import { SkeletonLoader } from '../../../components/shared/SkeletonLoader';
import { PageHeader } from '@/features/accounting/components/PageHeader';
import { useRealtimeNotifications } from '@/hooks/useRealtimeNotifications';
import { ACTION_ROLES, hasRole } from '@/config/routes';
import { useAuthStore } from '@/features/auth/stores/auth.store';
import { EmptyState } from '@/features/accounting/components/DataStates';

export default function DashboardPage() {
    useRealtimeNotifications();
    const role = useAuthStore((state) => state.user?.role);

    // Cada tarjeta se muestra solo si el rol puede leer su endpoint: así el
    // panel no dispara 403 ni muestra tarjetas con errores de permiso (F19/F24).
    const showShield = hasRole(role, ACTION_ROLES.FINANCIAL_SHIELD);
    const showFinance = hasRole(role, ACTION_ROLES.FINANCE_DASHBOARD);
    const showEco = hasRole(role, ACTION_ROLES.SUSTAINABILITY);
    const showInvoices = hasRole(role, ACTION_ROLES.INVOICES);
    const showAny = showShield || showFinance || showEco || showInvoices;

    return (
        <div className="space-y-6">
            <PageHeader
                title="Panel"
                description="Salud financiera, ventas y sostenibilidad de la empresa en un solo lugar."
            />

            {!showAny ? (
                <EmptyState
                    title="Tu panel no tiene indicadores para tu rol"
                    description="Usa el menú lateral para entrar a las secciones de tu trabajo."
                />
            ) : null}

            {/* SECCIÓN 1: ESCUDO FINANCIERO */}
            {showShield ? (
                <div className="grid gap-6 grid-cols-1">
                    <Suspense fallback={<SkeletonLoader variant="card" />}>
                        <FinancialShieldWidget />
                    </Suspense>
                </div>
            ) : null}

            {/* SECCIÓN 2: KPIs */}
            {showFinance ? (
                <Suspense fallback={<SkeletonLoader variant="card" rows={1} />}>
                    <KPIGrid />
                </Suspense>
            ) : null}

            {/* SECCIÓN 3: Bento Grid Layout */}
            <div className="grid gap-6 md:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
                {/* Gráfico de Ventas (Ocupa 2 columnas en pantallas grandes) */}
                {showFinance ? (
                    <div className="md:col-span-2 xl:col-span-2">
                        <Suspense fallback={<SkeletonLoader variant="card" />}>
                            <SalesChart />
                        </Suspense>
                    </div>
                ) : null}

                {/* EcoScore */}
                {showEco ? (
                    <div className="md:col-span-1 xl:col-span-1">
                        <Suspense fallback={<SkeletonLoader variant="card" />}>
                            <EcoScoreCard />
                        </Suspense>
                    </div>
                ) : null}

                {/* Actividad Reciente */}
                {showInvoices ? (
                    <div className="md:col-span-1 xl:col-span-1">
                        <Suspense fallback={<SkeletonLoader variant="card" />}>
                            <RecentInvoices />
                        </Suspense>
                    </div>
                ) : null}
            </div>
        </div>
    );
}
