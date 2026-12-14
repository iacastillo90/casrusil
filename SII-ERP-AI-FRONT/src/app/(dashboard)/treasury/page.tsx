"use client";

import { useEffect, useState } from "react";
import { Lock } from "lucide-react";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { Card } from "@/components/ui/card";
import { BankStatementUpload } from "@/features/treasury/components/BankStatementUpload";
import { ReconciliationInterface } from "@/features/treasury/components/ReconciliationInterface";
import { CashFlowChart } from "@/features/treasury/components/CashFlowChart";
import { LiquidityKPIs } from "@/features/treasury/components/LiquidityKPIs";
import { CashEntryModal } from "@/features/treasury/components/CashEntryModal";
import { CashEntriesList } from "@/features/treasury/components/CashEntriesList";
import { AiPredictiveChart } from "@/features/treasury/components/AiPredictiveChart";
import { MultiCurrencyPanel } from "@/features/treasury/components/MultiCurrencyPanel";
import { PageHeader } from "@/features/accounting/components/PageHeader";
import { EmptyState } from "@/features/accounting/components/DataStates";
import { useAuthStore } from "@/features/auth/stores/auth.store";
import { APP_ROUTES, canAccessPath } from "@/config/routes";

const RECONCILIATION_PATH = APP_ROUTES.PROTECTED.TREASURY.RECONCILIATION;

export default function TreasuryPage() {
    const role = useAuthStore((state) => state.user?.role);
    // El rol sale del store persistido: se lee después de montar para no
    // descuadrar el HTML del servidor.
    const [mounted, setMounted] = useState(false);
    useEffect(() => setMounted(true), []);
    // F32: la conciliación usa /bank-transactions (ADMIN y TREASURER). Un rol
    // sin ese permiso ve un estado vacío claro en vez del 403 crudo.
    const canReconcile = mounted && canAccessPath(RECONCILIATION_PATH, role);

    return (
        <div className="space-y-6">
            <PageHeader
                title="Tesorería y bancos"
                description="Saldo de caja y banco, movimientos de caja y proyección de cobros y pagos."
                actions={<CashEntryModal />}
            />

            <CashEntriesList />

            <Tabs defaultValue="ai-forecast" className="space-y-4">
                <TabsList>
                    <TabsTrigger value="ai-forecast">Proyección</TabsTrigger>
                    <TabsTrigger value="reconciliation">Conciliación bancaria</TabsTrigger>
                    <TabsTrigger value="cashflow">Flujo de caja clásico</TabsTrigger>
                </TabsList>

                <TabsContent value="ai-forecast" className="space-y-4">
                    <div className="grid grid-cols-1 xl:grid-cols-3 gap-6">
                        <div className="xl:col-span-2">
                            <AiPredictiveChart />
                        </div>
                        <div className="space-y-6">
                            <MultiCurrencyPanel />
                        </div>
                    </div>
                </TabsContent>

                <TabsContent value="reconciliation" className="space-y-4">
                    {!mounted ? null : canReconcile ? (
                        <>
                            <BankStatementUpload />
                            <ReconciliationInterface />
                        </>
                    ) : (
                        <Card data-testid="conciliacion-sin-permiso">
                            <EmptyState
                                icon={Lock}
                                title="Tu rol no tiene acceso a la conciliación bancaria"
                                description="La conciliación de movimientos y la importación de cartolas las hace un administrador o el tesorero en Conciliación bancaria. Pídeles que concilien o que te den ese permiso."
                            />
                        </Card>
                    )}
                </TabsContent>

                <TabsContent value="cashflow" className="space-y-4">
                    <LiquidityKPIs />
                    <CashFlowChart />
                </TabsContent>
            </Tabs>
        </div>
    );
}

