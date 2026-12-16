import { describe, expect, it } from "vitest";
import { toF29Preview, toTaxReconciliation } from "./f29";

const backend = {
    period: "2026-11",
    totalSalesTaxable: 1_000_000,
    totalSalesExempt: 50_000,
    totalPurchasesTaxable: 400_000,
    totalPurchasesExempt: 0,
    vatDebit: 190_000,
    vatCredit: 76_000,
    vatPayable: 114_000,
    vatRecoverable: 0,
    feeWithholding: 13_750,
    payrollTaxWithholding: 8_000,
    ppmBase: 1_050_000,
    ppmRate: 0.125,
    ppmAmount: 1_313,
    totalPayable: 137_063,
    details: [{ code: "538", description: "Débito Fiscal IVA", amount: 190_000 }],
};

describe("toF29Preview", () => {
    it("usa los campos reales del F29Report del backend", () => {
        const preview = toF29Preview(backend, "2026-11");
        expect(preview.taxableSales).toBe(1_000_000);
        expect(preview.taxablePurchases).toBe(400_000);
        expect(preview.vatPayable).toBe(114_000);
        expect(preview.feeWithholding).toBe(13_750);
        expect(preview.payrollTaxWithholding).toBe(8_000);
        expect(preview.ppmBase).toBe(1_050_000);
        expect(preview.ppmRate).toBe(0.125);
        expect(preview.ppmAmount).toBe(1_313);
        expect(preview.totalPayable).toBe(137_063);
        expect(preview.details).toHaveLength(1);
    });

    it("convierte campos faltantes en cero, nunca en NaN", () => {
        const preview = toF29Preview({}, "2026-11");
        expect(Object.values(preview).filter((v) => typeof v === "number" && Number.isNaN(v))).toHaveLength(0);
        expect(preview.totalPayable).toBe(0);
        expect(preview.details).toEqual([]);
    });
});

describe("toTaxReconciliation", () => {
    it("compara débito y crédito de IVA sin sumar PPM", () => {
        const rec = toTaxReconciliation(backend, "2026-11");
        expect(rec.difference).toBe(114_000);
        expect(rec.status).toBe("PENDING");
        expect(rec.ppmDebit).toBe(0);
    });

    it("marca remanente cuando el crédito supera al débito", () => {
        expect(toTaxReconciliation({ vatDebit: 10, vatCredit: 30 }, "2026-11").status).toBe("OVERPAID");
    });
});
