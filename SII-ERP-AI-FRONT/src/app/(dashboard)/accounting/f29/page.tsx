"use client";

import { useState } from "react";
import { F29Preview } from "@/features/accounting/components/F29Preview";
import { TaxSettingsCard } from "@/features/accounting/components/TaxSettingsCard";

/** Mes anterior en formato AAAA-MM: el F29 se declara en el mes siguiente al período. */
const previousMonth = () => {
    const d = new Date();
    d.setDate(1);
    d.setMonth(d.getMonth() - 1);
    return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}`;
};

export default function F29Page() {
    const [period, setPeriod] = useState(previousMonth);

    return (
        <div className="space-y-6">
            <div className="flex items-center justify-between">
                <h1 className="text-3xl font-bold tracking-tight">Formulario 29</h1>
                <label className="flex items-center gap-2 text-sm">
                    Período
                    <input
                        type="month"
                        value={period}
                        onChange={(e) => e.target.value && setPeriod(e.target.value)}
                        className="border rounded px-2 py-1"
                    />
                </label>
            </div>
            <F29Preview period={period} />
            <TaxSettingsCard />
        </div>
    );
}
