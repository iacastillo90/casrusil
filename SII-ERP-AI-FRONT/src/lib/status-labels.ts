/**
 * Etiquetas en español de todos los estados que llegan del backend (F40, F35).
 *
 * <p>
 * Es el único lugar donde se traduce un código de estado: las tablas, el
 * detalle, el panel, los PDF y los badges leen de aquí. Un código que no está
 * en el mapa se muestra tal cual llega, sin inventarle un significado.
 * </p>
 *
 * <p>
 * Una factura tiene dos estados independientes:
 * <ul>
 *   <li><b>Estado SII</b> (ciclo del DTE): se deriva de `origin` y `dteStatus`
 *   (ver {@link siiStatusOf}).</li>
 *   <li><b>Estado de pago</b>: el campo `status` del backend
 *   (`PaymentStatus`: PENDING, PAID, OVERDUE). Ver {@link paymentStatusOf}.</li>
 * </ul>
 * </p>
 */

/** Tono visual del badge (tokens del diseño v2). */
export type StatusTone = 'neutral' | 'info' | 'success' | 'warning' | 'danger' | 'signed';

export interface StatusInfo {
    label: string;
    tone: StatusTone;
}

/** Ciclo del DTE (estado SII) ya normalizado por {@link siiStatusOf}. */
export const SII_STATUS: Record<string, StatusInfo> = {
    PENDING: { label: 'Pendiente de envío', tone: 'neutral' },
    DRAFT: { label: 'Borrador', tone: 'neutral' },
    SIGNED: { label: 'Firmado', tone: 'signed' },
    SENT: { label: 'Enviado al SII', tone: 'info' },
    ACCEPTED: { label: 'Aceptado', tone: 'success' },
    ACCEPTED_WITH_OBJECTIONS: { label: 'Aceptado con reparos', tone: 'warning' },
    REJECTED: { label: 'Rechazado', tone: 'danger' },
    CANCELLED: { label: 'Anulado', tone: 'neutral' },
    // F18: documentos importados (RCV o archivo). Ya existen en el SII: no se envían.
    IMPORTED_SII: { label: 'Registrado en el SII', tone: 'info' },
    IMPORTED: { label: 'Importado', tone: 'neutral' },
};

/**
 * Estado de pago (`PaymentStatus` del backend). Las claves llevan el prefijo
 * `PAYMENT_` para no chocar con `PENDING` del ciclo SII.
 */
export const PAYMENT_STATUS: Record<string, StatusInfo> = {
    PAYMENT_PENDING: { label: 'Pago pendiente', tone: 'warning' },
    PAYMENT_PAID: { label: 'Pagada', tone: 'success' },
    PAYMENT_OVERDUE: { label: 'Vencida', tone: 'danger' },
};

/** Otros estados que el backend entrega como código (CAF, honorarios, etc.). */
export const OTHER_STATUS: Record<string, StatusInfo> = {
    // CAF (`CafStatusDto.estado`)
    VIGENTE: { label: 'Vigente', tone: 'success' },
    POR_AGOTARSE: { label: 'Por agotarse', tone: 'warning' },
    AGOTADO: { label: 'Agotado', tone: 'danger' },
    VENCIDO: { label: 'Vencido', tone: 'danger' },
    // Boletas de honorarios (`FeeReceipt.status`)
    VALID: { label: 'Vigente', tone: 'success' },
    VOID: { label: 'Anulada', tone: 'neutral' },
    NULLIFIED: { label: 'Anulada', tone: 'neutral' },
    // Estados del SII en español (dteStatus crudo)
    PENDIENTE: { label: 'Pendiente de envío', tone: 'neutral' },
    ENVIADO: { label: 'Enviado al SII', tone: 'info' },
    ACEPTADO: { label: 'Aceptado', tone: 'success' },
    ACEPTADO_CON_REPAROS: { label: 'Aceptado con reparos', tone: 'warning' },
    RECHAZADO: { label: 'Rechazado', tone: 'danger' },
};

const normalize = (code: string | null | undefined): string =>
    typeof code === 'string' ? code.trim().toUpperCase() : '';

/** Información de un estado SII o de otro tipo (CAF, honorarios). */
export function statusInfo(code: string | null | undefined): StatusInfo | null {
    const key = normalize(code);
    return SII_STATUS[key] ?? PAYMENT_STATUS[key] ?? OTHER_STATUS[key] ?? null;
}

/** Etiqueta en español de un estado; si no se conoce, el código tal cual. */
export function statusLabel(code: string | null | undefined): string {
    return statusInfo(code)?.label ?? (code ?? '');
}

/** Clave de {@link PAYMENT_STATUS} para un `PaymentStatus` del backend. */
export function paymentStatusOf(status: string | null | undefined): string | null {
    const key = normalize(status);
    if (key === 'PAID' || key === 'PENDING' || key === 'OVERDUE') return `PAYMENT_${key}`;
    return null;
}

/** Etiqueta del estado de pago ("Pagada", "Pago pendiente", "Vencida"). */
export function paymentStatusLabel(status: string | null | undefined): string {
    const key = paymentStatusOf(status);
    return key ? PAYMENT_STATUS[key].label : statusLabel(status);
}

interface SiiStatusSource {
    origin?: string | null;
    dteStatus?: string | null;
    ownEmission?: boolean;
}

/**
 * Estado SII que se muestra de un documento (F18, F40).
 *
 * <p>
 * Un documento importado (RCV o archivo) ya está en el SII. Uno emitido aquí
 * sigue su `dteStatus` (PENDIENTE → ENVIADO → ACEPTADO/RECHAZADO). Nunca se
 * usa el campo `status`, que es el estado de pago: antes una boleta del POS
 * (status PAID) mostraba "PAID" como si fuera su estado SII.
 * </p>
 */
export function siiStatusOf(source: SiiStatusSource): string {
    const ownEmission = source.ownEmission ?? source.origin === 'DTE_EMISSION';
    if (!ownEmission) {
        return source.origin === 'MANUAL_IMPORT' ? 'IMPORTED' : 'IMPORTED_SII';
    }
    const dte = normalize(source.dteStatus);
    if (dte === 'ENVIADO' || dte === 'SENT') return 'SENT';
    if (dte === 'ACEPTADO_CON_REPAROS' || dte === 'ACCEPTED_WITH_OBJECTIONS') return 'ACCEPTED_WITH_OBJECTIONS';
    if (dte.startsWith('ACEPTADO') || dte === 'ACCEPTED') return 'ACCEPTED';
    if (dte.startsWith('RECHAZ') || dte === 'REJECTED') return 'REJECTED';
    if (dte === 'ANULADO' || dte === 'CANCELLED') return 'CANCELLED';
    return 'PENDING';
}

/** Origen del vencimiento (`dueDateSource`, B33 de H1). */
const DUE_DATE_SOURCES: Record<string, string> = {
    CONTADO: 'Contado',
    DOCUMENTO: 'Según documento',
    PLAZO_LEGAL_30_DIAS: 'Plazo legal 30 días',
};

/** "Contado", "Según documento" o "Plazo legal 30 días"; vacío si no viene. */
export function dueDateSourceLabel(source: string | null | undefined): string {
    const key = normalize(source);
    return key ? DUE_DATE_SOURCES[key] ?? (source ?? '') : '';
}

/** Acciones del historial de una factura (`InvoiceAuditLog.ACTION_*`). */
const AUDIT_ACTIONS: Record<string, string> = {
    CREATED: 'Creada',
    UPDATED: 'Modificada',
    SENT: 'Enviada por correo',
    STATUS_UPDATED: 'Estado SII actualizado',
};

export function auditActionLabel(action: string | null | undefined): string {
    return AUDIT_ACTIONS[normalize(action)] ?? (action ?? '');
}

/**
 * Detalle del historial en español. El backend guarda textos en inglés
 * ("Invoice folio 201 created"); se traducen los conocidos y el resto se deja
 * tal cual (pendiente en el backend: guardar el texto en español).
 */
export function auditDetailLabel(detail: string | null | undefined): string {
    if (!detail) return '';
    const created = /^Invoice folio (\S+) created$/i.exec(detail);
    if (created) return `Factura folio ${created[1]} creada`;
    const updated = /^Invoice folio (\S+) updated$/i.exec(detail);
    if (updated) return `Factura folio ${updated[1]} modificada`;
    const sent = /^Invoice folio (\S+) sent to (.+)$/i.exec(detail);
    if (sent) return `Factura folio ${sent[1]} enviada a ${sent[2]}`;
    return detail;
}
