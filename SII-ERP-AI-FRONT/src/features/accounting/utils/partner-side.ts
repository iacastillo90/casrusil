/** DTO real de `GET /accounting/ledger/partners` (PartnerSummaryDTO). */
export interface PartnerSummary {
    rut: string;
    name: string;
    totalDebt: number;
    overdueDebt: number;
    pendingInvoices: number;
    lastMovement: string | null;
    /** Lado de la cuenta con saldo: CUSTOMER (Clientes 1105xx) o SUPPLIER (Proveedores 2101xx). */
    partnerType: 'CUSTOMER' | 'SUPPLIER' | string;
    nextDueDate: string | null;
}

/**
 * Separa clientes y proveedores por el lado de la cuenta que informa el backend.
 * Un mismo RUT puede aparecer en ambas listas si tiene saldo en las dos cuentas.
 */
export function splitPartnersBySide(partners: PartnerSummary[]): {
    customers: PartnerSummary[];
    suppliers: PartnerSummary[];
} {
    return {
        customers: partners.filter((p) => p.partnerType === 'CUSTOMER'),
        suppliers: partners.filter((p) => p.partnerType === 'SUPPLIER'),
    };
}
