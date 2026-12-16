"use client";

import { useMemo, useState } from "react";
import { endOfMonth, startOfMonth } from "date-fns";
import { useLedger } from "@/features/accounting/hooks/useAccounting";
import { JournalEntryTable } from "@/features/accounting/components/JournalEntryTable";

const currentMonth = () => {
    const d = new Date();
    return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}`;
};

/**
 * Libro diario del mes elegido. Antes esta página nunca pedía los asientos al backend (siempre
 * mostraba la tabla vacía) y tenía un botón "Limpiar Noviembre" que no hacía nada.
 */
export default function LedgerPage() {
    const [month, setMonth] = useState(currentMonth);
    const { from, to } = useMemo(() => {
        const [y, m] = month.split("-").map(Number);
        const first = new Date(y, m - 1, 1);
        return { from: startOfMonth(first), to: endOfMonth(first) };
    }, [month]);
    const { data: entries, isLoading, error } = useLedger(from, to);

    return (
        <div className="space-y-6">
            <div className="flex justify-between items-center">
                <h1 className="text-3xl font-bold tracking-tight">Libro Diario</h1>
                <label className="flex items-center gap-2 text-sm">
                    Mes
                    <input
                        type="month"
                        value={month}
                        onChange={(e) => e.target.value && setMonth(e.target.value)}
                        className="border rounded px-2 py-1"
                    />
                </label>
            </div>
            {error ? (
                <div className="text-red-600">No se pudo cargar el libro diario.</div>
            ) : (
                <JournalEntryTable entries={entries ?? []} isLoading={isLoading} />
            )}
        </div>
    );
}
