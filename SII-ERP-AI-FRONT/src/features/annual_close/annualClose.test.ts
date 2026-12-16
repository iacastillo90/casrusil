import { describe, expect, it } from "vitest";
import { toAnnualCloseResult } from "./annualClose";

describe("toAnnualCloseResult", () => {
    it("convierte la respuesta del backend en números", () => {
        const r = toAnnualCloseResult({ fiscalYear: 2026, rli: "10000000", calculatedTax: 1250000, totalPPM: 12000,
            taxToPayOrReturn: 1238000 }, 2026);
        expect(r.rli).toBe(10_000_000);
        expect(r.taxToPayOrReturn).toBe(1_238_000);
        expect(r.totalAdditions).toBe(0);
    });

    it("usa el año pedido si la respuesta no lo trae", () => {
        expect(toAnnualCloseResult({}, 2025).fiscalYear).toBe(2025);
    });
});
