import { describe, expect, it } from "vitest";
import { toTrialBalance } from "./trialBalance";

describe("toTrialBalance", () => {
    it("lleva las ocho columnas a números", () => {
        const tb = toTrialBalance({
            from: "2026-01-01", to: "2026-12-31", result: "600", balanced: true,
            rows: [{ code: "410101", name: "Ventas", debits: 0, credits: "1000", creditBalance: 1000, gains: 1000 }],
            totals: { debits: 1590, credits: 1590 },
        });
        expect(tb.rows[0].gains).toBe(1000);
        expect(tb.rows[0].losses).toBe(0);
        expect(tb.totals.credits).toBe(1590);
        expect(tb.result).toBe(600);
        expect(tb.balanced).toBe(true);
    });

    it("no falla con una respuesta vacía", () => {
        const tb = toTrialBalance(undefined);
        expect(tb.rows).toEqual([]);
        expect(tb.balanced).toBe(false);
    });
});
