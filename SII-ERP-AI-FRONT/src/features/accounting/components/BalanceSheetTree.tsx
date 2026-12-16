"use client";

import { useMemo, useState } from "react";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { ChevronRight, Folder, Calculator, TrendingUp, TrendingDown } from "lucide-react";
import { formatCLP } from "@/lib/formatters";
import { AccountNode, BalanceSheet } from "../services/accounting.service";
import { buildBalanceTree, groupCodes, nodeTotal } from "../utils/balanceTree";

interface BalanceSheetTreeProps {
    /** Balance que entrega GET /accounting/balance-sheet; el árbol se arma con sus cuentas. */
    data: BalanceSheet;
}

const TYPE_COLOR: Record<AccountNode["type"], string> = {
    ASSET: "text-green-600",
    LIABILITY: "text-red-600",
    EQUITY: "text-blue-600",
    REVENUE: "text-violet-600",
    EXPENSE: "text-orange-600",
};

export const BalanceSheetTree = ({ data }: BalanceSheetTreeProps) => {
    const tree = useMemo(() => buildBalanceTree(data.lines ?? []), [data.lines]);
    const allGroups = useMemo(() => groupCodes(tree), [tree]);
    // Las tres clases (activo, pasivo, patrimonio) parten abiertas.
    const [expanded, setExpanded] = useState<Set<string>>(() => new Set(["1", "2", "3"]));
    const allOpen = allGroups.length > 0 && allGroups.every((c) => expanded.has(c));

    const toggle = (code: string) => {
        setExpanded((prev) => {
            const next = new Set(prev);
            if (next.has(code)) next.delete(code);
            else next.add(code);
            return next;
        });
    };

    const renderNode = (node: AccountNode, level = 0): React.ReactNode => {
        const padding = level * 16;
        if (!node.isLeaf) {
            const open = expanded.has(node.code);
            return (
                <div key={node.code}>
                    <button
                        type="button"
                        className="flex w-full items-center py-2 px-3 hover:bg-gray-50 rounded text-left"
                        style={{ paddingLeft: `${padding + 8}px` }}
                        onClick={() => toggle(node.code)}
                        aria-expanded={open}
                    >
                        <ChevronRight className={`h-4 w-4 mr-1 transition-transform ${open ? "rotate-90" : ""}`} />
                        <Folder className={`h-4 w-4 mr-2 ${TYPE_COLOR[node.type]}`} />
                        <span className="font-medium mr-2">{node.name}</span>
                        <span className="text-xs text-muted-foreground ml-auto">{formatCLP(nodeTotal(node), false)}</span>
                    </button>
                    {open && (
                        <div className="border-l border-gray-200">
                            {(node.children ?? []).map((child) => renderNode(child, level + 1))}
                        </div>
                    )}
                </div>
            );
        }
        const Icon = node.type === "ASSET" ? TrendingUp : node.type === "LIABILITY" ? TrendingDown : Calculator;
        return (
            <div
                key={node.code}
                className="flex items-center py-2 px-3 hover:bg-gray-50 rounded"
                style={{ paddingLeft: `${padding + 24}px` }}
            >
                <Icon className={`h-4 w-4 mr-2 ${TYPE_COLOR[node.type]}`} />
                {/^\d+$/.test(node.code) && (
                    <span className="text-xs text-muted-foreground mr-2 tabular-nums">{node.code}</span>
                )}
                <span className="text-sm mr-2">{node.name}</span>
                {/* Un saldo negativo (por ejemplo, depreciación acumulada) se muestra con su signo. */}
                <span className="text-xs text-muted-foreground ml-auto">{formatCLP(node.balance ?? 0, false)}</span>
            </div>
        );
    };

    const difference = data.totalAssets - (data.totalLiabilities + data.totalEquity);

    return (
        <Card className="w-full">
            <CardHeader>
                <CardTitle className="flex items-center gap-2">
                    <Calculator className="h-5 w-5" />
                    Árbol de Cuentas (Balance)
                </CardTitle>
                <CardDescription>Cuentas con saldo a la fecha de corte, agrupadas según el plan de cuentas</CardDescription>
            </CardHeader>

            <CardContent>
                <div className="flex justify-between items-center mb-3 text-sm">
                    <span className="text-muted-foreground">
                        Verificación:{" "}
                        {Math.abs(difference) < 1 ? "✓ Activo = Pasivo + Patrimonio" : `Desbalance de ${formatCLP(difference, false)}`}
                    </span>
                    {allGroups.length > 0 && (
                        <Button
                            variant="ghost"
                            size="sm"
                            onClick={() => setExpanded(allOpen ? new Set() : new Set(allGroups))}
                        >
                            {allOpen ? "Contraer todo" : "Expandir todo"}
                        </Button>
                    )}
                </div>

                {tree.length > 0 ? (
                    <div className="border rounded-lg overflow-hidden p-2">{tree.map((node) => renderNode(node))}</div>
                ) : (
                    <div className="text-center py-8 text-muted-foreground">
                        No hay cuentas con saldo a esta fecha.
                    </div>
                )}
            </CardContent>
        </Card>
    );
};
