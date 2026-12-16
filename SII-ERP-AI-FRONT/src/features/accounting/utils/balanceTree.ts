import type { AccountNode, BalanceLine } from "../services/accounting.service";

/** Nombres de los grupos del plan de cuentas (código de 1 y 2 dígitos). */
const GROUP_NAMES: Record<string, string> = {
    "1": "Activo",
    "11": "Activo corriente",
    "12": "Activo no corriente",
    "2": "Pasivo",
    "21": "Pasivo corriente",
    "22": "Pasivo no corriente",
    "3": "Patrimonio",
};

const ROOT_TYPE: Record<string, AccountNode["type"]> = { "1": "ASSET", "2": "LIABILITY", "3": "EQUITY" };

/** Código del resultado del ejercicio (lo manda el backend en lugar de una cuenta). */
export const RESULT_CODE = "RESULTADO";

/**
 * Arma el árbol Activo / Pasivo / Patrimonio a partir de las cuentas con saldo del balance.
 *
 * Las cuentas se agrupan por el primer dígito del código (clase) y, en activo y pasivo, por los
 * dos primeros (corriente / no corriente). El resultado del ejercicio va directo bajo Patrimonio.
 * Una cuenta cuyo código no empieza con 1, 2 o 3 se ubica por su tipo, para que ningún saldo
 * quede fuera del árbol.
 */
export function buildBalanceTree(lines: BalanceLine[]): AccountNode[] {
    const roots = new Map<string, AccountNode>();

    const ensure = (code: string, parent?: AccountNode): AccountNode => {
        const map = parent ? null : roots;
        const existing = map ? map.get(code) : parent!.children!.find((c) => c.code === code);
        if (existing) return existing;
        const root = code.charAt(0);
        const node: AccountNode = {
            code,
            name: GROUP_NAMES[code] ?? `Grupo ${code}`,
            type: ROOT_TYPE[root] ?? "ASSET",
            isLeaf: false,
            children: [],
        };
        if (map) map.set(code, node);
        else parent!.children!.push(node);
        return node;
    };

    for (const line of lines) {
        const leaf: AccountNode = {
            code: line.code,
            name: line.name,
            type: line.type,
            isLeaf: true,
            balance: Number(line.balance),
        };
        if (line.code === RESULT_CODE) {
            ensure("3").children!.push(leaf);
            continue;
        }
        let rootCode = line.code.charAt(0);
        if (!ROOT_TYPE[rootCode]) {
            rootCode = line.type === "LIABILITY" ? "2" : line.type === "EQUITY" ? "3" : "1";
        }
        const root = ensure(rootCode);
        const group = line.code.slice(0, 2);
        const useGroup = rootCode !== "3" && line.code.length > 2 && group.charAt(0) === rootCode;
        (useGroup ? ensure(group, root) : root).children!.push(leaf);
    }

    const sortTree = (nodes: AccountNode[]): AccountNode[] =>
        nodes
            .sort((a, b) => {
                // El resultado del ejercicio siempre al final de Patrimonio.
                if (a.code === RESULT_CODE) return 1;
                if (b.code === RESULT_CODE) return -1;
                return a.code.localeCompare(b.code);
            })
            .map((n) => (n.children ? { ...n, children: sortTree(n.children) } : n));

    return sortTree([...roots.values()]);
}

/** Suma los saldos de las hojas bajo un nodo. */
export function nodeTotal(node: AccountNode): number {
    if (node.isLeaf) return node.balance ?? 0;
    return (node.children ?? []).reduce((sum, child) => sum + nodeTotal(child), 0);
}

/** Códigos de todos los grupos, para expandir el árbol completo. */
export function groupCodes(nodes: AccountNode[]): string[] {
    return nodes.flatMap((n) => (n.isLeaf ? [] : [n.code, ...groupCodes(n.children ?? [])]));
}
