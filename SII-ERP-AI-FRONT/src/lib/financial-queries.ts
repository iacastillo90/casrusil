import type { QueryClient } from '@tanstack/react-query';

/**
 * Consultas de React Query que muestran saldos, deudas o asientos. Un pago o un
 * movimiento de caja cambia todas: se invalidan juntas para que cuentas
 * corrientes, facturas, tesorería y panel se actualicen sin recargar (F38, F43).
 */
export const FINANCIAL_QUERY_KEYS: readonly (readonly string[])[] = [
    // Facturas (lista, detalle y panel) y reportes que las leen
    ['invoices'],
    ['reports'],
    // Cuentas corrientes
    ['partner-ledger-invoices'],
    ['partner-movements'],
    // Tesorería
    ['treasury-ai-forecast'],
    ['treasury-cash-entries'],
    ['bank-transactions'],
    // Panel
    ['dashboard-metrics'],
    ['financial-shield'],
    ['recent-activity'],
    // Contabilidad
    ['accounting-entries'],
    ['balance-sheet'],
];

/**
 * Invalida las consultas financieras. `except` deja fuera claves que no deben
 * recargarse todavía (por ejemplo `partner-ledger` mientras un diálogo que vive
 * dentro de esa lista sigue abierto).
 */
export function invalidateFinancialQueries(
    queryClient: QueryClient,
    { includePartnerLedger = true }: { includePartnerLedger?: boolean } = {},
): Promise<unknown> {
    const keys = includePartnerLedger
        ? [...FINANCIAL_QUERY_KEYS, ['partner-ledger']]
        : FINANCIAL_QUERY_KEYS;
    return Promise.all(keys.map((queryKey) => queryClient.invalidateQueries({ queryKey: [...queryKey] })));
}
