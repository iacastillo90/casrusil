import { describe, expect, it } from "vitest";
import { buildBalanceTree, groupCodes, nodeTotal, RESULT_CODE } from "./balanceTree";
import type { BalanceLine } from "../services/accounting.service";

const lines: BalanceLine[] = [
    { code: "110201", name: "Banco", type: "ASSET", balance: 1_000_000 },
    { code: "110801", name: "IVA crédito fiscal", type: "ASSET", balance: 190_000 },
    { code: "120101", name: "Activo fijo", type: "ASSET", balance: 600_000 },
    { code: "120901", name: "Depreciación acumulada", type: "ASSET", balance: -50_000 },
    { code: "210101", name: "Proveedores", type: "LIABILITY", balance: 400_000 },
    { code: "310101", name: "Capital", type: "EQUITY", balance: 1_000_000 },
    { code: RESULT_CODE, name: "UTILIDAD DEL EJERCICIO", type: "EQUITY", balance: 340_000 },
];

describe("buildBalanceTree", () => {
    it("agrupa por clase y por corriente / no corriente", () => {
        const tree = buildBalanceTree(lines);
        expect(tree.map((n) => n.name)).toEqual(["Activo", "Pasivo", "Patrimonio"]);
        const activo = tree[0];
        expect(activo.children!.map((n) => n.name)).toEqual(["Activo corriente", "Activo no corriente"]);
        expect(activo.children![0].children!.map((n) => n.code)).toEqual(["110201", "110801"]);
    });

    it("suma los saldos con su signo, también los negativos", () => {
        const [activo, pasivo, patrimonio] = buildBalanceTree(lines);
        expect(nodeTotal(activo)).toBe(1_740_000);
        expect(nodeTotal(activo.children![1])).toBe(550_000);
        expect(nodeTotal(pasivo)).toBe(400_000);
        expect(nodeTotal(patrimonio)).toBe(1_340_000);
        // La ecuación contable cuadra con los mismos datos.
        expect(nodeTotal(activo)).toBe(nodeTotal(pasivo) + nodeTotal(patrimonio));
    });

    it("deja el resultado del ejercicio al final del patrimonio", () => {
        const patrimonio = buildBalanceTree(lines)[2];
        const last = patrimonio.children![patrimonio.children!.length - 1];
        expect(last.code).toBe(RESULT_CODE);
    });

    it("ubica por su tipo una cuenta con código fuera del plan", () => {
        const tree = buildBalanceTree([{ code: "9001", name: "Cuenta rara", type: "LIABILITY", balance: 10 }]);
        expect(tree).toHaveLength(1);
        expect(tree[0].name).toBe("Pasivo");
        expect(nodeTotal(tree[0])).toBe(10);
    });

    it("sin cuentas devuelve un árbol vacío", () => {
        expect(buildBalanceTree([])).toEqual([]);
    });

    it("lista los grupos para expandir todo", () => {
        expect(groupCodes(buildBalanceTree(lines))).toEqual(["1", "11", "12", "2", "21", "3"]);
    });
});
