import api from '@/lib/axios';

/** Cuenta desde la que sale (o a la que entra) el pago. */
export type PaymentAccount = 'BANCO' | 'CAJA';

/** Request de `POST /accounting/ledger/partners/payments` (PartnerPaymentRequest). */
export interface PartnerPaymentRequest {
    invoiceId: string;
    /** Fecha contable del pago (YYYY-MM-DD); su período debe estar abierto. */
    fecha: string;
    monto: number;
    cuenta: PaymentAccount;
}

/** Respuesta 201 (PartnerPaymentResponse). */
export interface PartnerPaymentResponse {
    entryId: string;
    invoiceId: string;
    fecha: string;
    monto: number;
    cuenta: PaymentAccount;
    saldoAnterior: number;
    saldoPendiente: number;
    /** PAID si el saldo quedó en 0; si no, PENDING. */
    estadoFactura: 'PAID' | 'PENDING' | string;
}

/** Movimiento de `GET /accounting/ledger/partners/{rut}/movements` (PartnerMovementDTO). */
export interface PartnerMovement {
    id: string;
    date: string;
    description: string;
    amount: number;
    balanceAfter: number;
    status: string;
    partnerType: 'CUSTOMER' | 'SUPPLIER' | string;
    dueDate: string | null;
}

/** Factura tal como la devuelve `GET /invoices` (solo los campos que se usan aquí). */
export interface LedgerInvoiceDto {
    id: string;
    folio: number;
    date: string;
    totalAmount: number;
    status: string;
    transactionType?: 'SALE' | 'PURCHASE';
    issuerRut?: string | null;
    receiverRut?: string | null;
}

/** Factura de una contraparte con su saldo pendiente según los asientos. */
export interface PayableInvoice {
    id: string;
    folio: number;
    date: string;
    totalAmount: number;
    pendingBalance: number;
    status: string;
}

export async function registerPartnerPayment(request: PartnerPaymentRequest): Promise<PartnerPaymentResponse> {
    const { data } = await api.post<PartnerPaymentResponse>('/accounting/ledger/partners/payments', request);
    return data;
}

export async function fetchPartnerMovements(rut: string): Promise<PartnerMovement[]> {
    const { data } = await api.get<PartnerMovement[]>(
        `/accounting/ledger/partners/${encodeURIComponent(rut)}/movements`
    );
    return data ?? [];
}

export async function fetchInvoicesForLedger(): Promise<LedgerInvoiceDto[]> {
    const { data } = await api.get<LedgerInvoiceDto[]>('/invoices');
    return data ?? [];
}

/** Mismo criterio que `PartnerLedgerService.normalizeRut` del backend. */
export function normalizeRut(rut: string | null | undefined): string {
    return (rut ?? '').replace(/[.\s]/g, '').trim().toUpperCase();
}

/** Folio de un documento en las cuentas corrientes: "Factura Electrónica #123". */
const DOCUMENT_FOLIO = /#\s*(\d+)\s*$/;
/** Folio de un pago registrado: "Cobro factura N° 123 — …" o "Pago factura N° 123 — …". */
const PAYMENT_FOLIO = /^(?:Cobro|Pago) factura N° (\d+)/i;

/**
 * Facturas de una contraparte que se pueden pagar, con su saldo pendiente.
 *
 * <p>
 * Solo entran las facturas con asiento (un cargo en la cuenta corriente con su
 * folio): el backend responde 422 si se intenta pagar una sin asiento. Las notas
 * de crédito no aparecen porque son abonos, no cargos.
 * </p>
 * <p>
 * Saldo = total − pagos registrados contra ese folio (asientos "Cobro/Pago
 * factura N° …" de `POST /payments`). Una factura PAID tiene saldo 0. El backend
 * vuelve a validar el monto: si el saldo calculado aquí quedó desfasado, el 422
 * de sobrepago muestra el saldo real.
 * </p>
 */
export function payableInvoices(
    partnerRut: string,
    partnerType: string,
    invoices: LedgerInvoiceDto[],
    movements: PartnerMovement[]
): PayableInvoice[] {
    const rut = normalizeRut(partnerRut);
    const transactionType = partnerType === 'SUPPLIER' ? 'PURCHASE' : 'SALE';
    const ownMovements = movements.filter((m) => (m.partnerType ?? partnerType) === partnerType);

    const documentFolios = new Set<number>();
    const paidByFolio = new Map<number, number>();
    for (const movement of ownMovements) {
        const description = (movement.description ?? '').trim();
        if (movement.amount > 0) {
            const match = DOCUMENT_FOLIO.exec(description);
            if (match) documentFolios.add(Number(match[1]));
        } else if (movement.amount < 0) {
            const match = PAYMENT_FOLIO.exec(description);
            if (match) {
                const folio = Number(match[1]);
                paidByFolio.set(folio, (paidByFolio.get(folio) ?? 0) + Math.abs(movement.amount));
            }
        }
    }

    return invoices
        .filter((invoice) => (invoice.transactionType ?? 'SALE') === transactionType)
        .filter((invoice) =>
            normalizeRut(transactionType === 'SALE' ? invoice.receiverRut : invoice.issuerRut) === rut
        )
        .filter((invoice) => documentFolios.has(Number(invoice.folio)))
        .map((invoice) => {
            const paid = paidByFolio.get(Number(invoice.folio)) ?? 0;
            const pendingBalance =
                invoice.status === 'PAID' ? 0 : Math.max(0, Number(invoice.totalAmount) - paid);
            return {
                id: invoice.id,
                folio: Number(invoice.folio),
                date: invoice.date,
                totalAmount: Number(invoice.totalAmount),
                pendingBalance,
                status: pendingBalance === 0 ? 'PAID' : invoice.status,
            };
        })
        .sort((a, b) => (a.date ?? '').localeCompare(b.date ?? '') || a.folio - b.folio);
}

/** Etiqueta en español del estado de pago de una factura. */
export function paymentStatusLabel(status: string): string {
    return status === 'PAID' ? 'Pagada' : 'Pendiente';
}

/** Fecha local de hoy en formato YYYY-MM-DD (el input date y el backend la usan así). */
export function todayIso(now: Date = new Date()): string {
    const month = String(now.getMonth() + 1).padStart(2, '0');
    const day = String(now.getDate()).padStart(2, '0');
    return `${now.getFullYear()}-${month}-${day}`;
}
