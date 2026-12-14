export type DteStatus = 'DRAFT' | 'SIGNED' | 'SENT' | 'ACCEPTED' | 'REJECTED';

export interface InvoiceLine {
    id: string;
    description: string;
    quantity: number;
    unitPrice: number;
    lineTotal: number;
}

export interface Invoice {
    id: string;
    folio: number;
    /** Estado de pago del backend (`PaymentStatus`): PENDING, PAID u OVERDUE. */
    status: string;
    /** Estado SII para mostrar (`siiStatusOf` en lib/status-labels): IMPORTED_SII, IMPORTED, SENT, PENDING… */
    displayStatus?: string;
    /** SII_SYNC, MANUAL_IMPORT o DTE_EMISSION. */
    origin?: string;
    /** true si lo emitió este sistema con folio de un CAF propio. */
    ownEmission?: boolean;
    dteStatus?: string;
    issuerRut: string;
    /** Razón social del emisor (`businessName` en el backend). */
    issuerName?: string;
    /**
     * Razón social del receptor (`receiverName` del backend). Puede venir vacía
     * en documentos antiguos; en ese caso la UI muestra el RUT formateado.
     */
    recipientName: string;
    recipientRut: string;
    /**
     * La otra parte del documento: el cliente en una venta, el proveedor en una
     * compra. Es lo que se muestra en la lista (F5).
     */
    counterpartyName: string;
    counterpartyRut: string;
    lines: InvoiceLine[];
    netAmount: number;
    taxAmount: number;
    totalAmount: number;
    issueDate: string;
    dueDate?: string;
    /** Origen del vencimiento: CONTADO, DOCUMENTO o PLAZO_LEGAL_30_DIAS (B33). */
    dueDateSource?: string;
    transactionType?: 'SALE' | 'PURCHASE';
}

/**
 * Fila genérica usada por los reportes PDF (GenericReportPDF).
 * Se expone desde este módulo porque los reportes comparten el dominio
 * de facturación/contabilidad.
 */
export interface ReportItem {
    date: string;
    description: string;
    amount: number;
}
