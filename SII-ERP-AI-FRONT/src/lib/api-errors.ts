import { HttpError } from '@/lib/axios';

/**
 * Códigos de error estables del backend (`ErrorResponse.errorCode`) y su texto
 * en español. El front traduce por código, no por el mensaje, para no depender
 * del idioma ni del formato del backend (F35, F43).
 *
 * Si un código no está aquí se usa el mensaje del backend y, si no hay, uno
 * genérico.
 */
export const API_ERROR_MESSAGES: Record<string, string> = {
    // Pagos (H1, POST /accounting/ledger/partners/payments)
    PAYMENT_EXCEEDS_BALANCE: 'El monto supera el saldo pendiente de la factura.',
    PAYMENT_PERIOD_CLOSED: 'El período contable de esa fecha está cerrado: elige una fecha de un período abierto.',
    PAYMENT_INVOICE_NOT_POSTED: 'La factura todavía no tiene asiento contable: no se le puede registrar un pago.',
    PAYMENT_INVALID_AMOUNT: 'El monto del pago debe ser mayor que cero.',
    // SII (F35-back)
    SII_TOKEN_MISSING: 'Falta conectar la empresa con el SII (certificado o token). Configúralo antes de continuar.',
    // Reclasificación de 4299/5299 (H3, /accounting/reclassifications)
    RECLASSIFICATION_PERIOD_CLOSED: 'El período contable de esa fecha está cerrado: elige una fecha de un período abierto.',
    RECLASSIFICATION_EXCEEDS_PENDING: 'El monto supera lo pendiente de reclasificar de ese movimiento.',
    RECLASSIFICATION_INVALID_AMOUNT: 'El monto a reclasificar debe ser mayor que cero.',
    RECLASSIFICATION_INVALID_TARGET: 'Elige una cuenta destino activa del plan de cuentas (no otra cuenta por clasificar).',
    RECLASSIFICATION_NOT_PENDING: 'Ese movimiento ya no tiene saldo pendiente de reclasificar.',
    RECLASSIFICATION_NOT_REVERSIBLE: 'Ese asiento no es una reclasificación vigente: no se puede reversar.',
    // Certificado digital y envío al SII (D8, /onboarding)
    CERTIFICATE_INVALID_FILE: 'El archivo no es un certificado .p12 o .pfx válido.',
    CERTIFICATE_PASSWORD_REQUIRED: 'Ingresa la contraseña del certificado.',
    CERTIFICATE_WRONG_PASSWORD: 'La contraseña del certificado es incorrecta.',
    CERTIFICATE_EXPIRED: 'El certificado está vencido: renuévalo con tu proveedor y vuelve a cargarlo.',
    CERTIFICATE_NOT_YET_VALID: 'El certificado todavía no está vigente.',
    CERTIFICATE_RUT_UNREADABLE: 'No se pudo leer el RUT del titular en el certificado.',
    CERTIFICATE_HOLDER_NOT_NATURAL_PERSON: 'El certificado debe ser de una persona natural (representante legal o firmante autorizado), no de otra empresa.',
    CERTIFICATE_NOT_FOUND: 'La empresa todavía no tiene un certificado digital cargado.',
    CERTIFICATE_STORED_UNREADABLE: 'No se pudo abrir el certificado guardado: vuelve a cargarlo.',
    SII_SENDER_NOT_AUTHORIZED: 'El SII rechazó el envío: el firmante del certificado no está autorizado para enviar documentos de esta empresa.',
    SII_COMPANY_NOT_AUTHORIZED: 'El SII rechazó el envío: la empresa no está autorizada para emitir documentos electrónicos.',
    SII_UPLOAD_REJECTED: 'El SII rechazó el envío del documento.',
    // Factura desde cotización (D12, /invoices/drafts)
    INVOICE_DRAFT_ALREADY_EMITTED: 'Este borrador ya se emitió. Revisa el documento en Facturación.',
    INVOICE_DRAFT_DISCARDED: 'Este borrador se descartó: ya no se puede emitir.',
    INVOICE_DRAFT_TYPE_MISMATCH: 'El tipo de documento no corresponde a las líneas: es factura exenta (34) solo si todas las líneas son exentas.',
    // Generales
    RATE_LIMITED: 'Demasiadas solicitudes seguidas. Espera un momento e inténtalo de nuevo.',
    INSUFFICIENT_DATA: 'No hay datos suficientes para calcular este resultado.',
};

/**
 * Mensajes crudos en inglés que el backend todavía puede devolver sin código
 * (F35). Se dejan de usar cuando el backend entregue su código estable.
 */
const LEGACY_MESSAGES: { pattern: RegExp; message: string }[] = [
    {
        pattern: /SII Token not found/i,
        message: 'Falta conectar la empresa con el SII (certificado o token). Configúralo antes de continuar.',
    },
];

/** Código de error estable de la respuesta (`errorCode` o `code`), si viene. */
export function apiErrorCodeOf(error: unknown): string | undefined {
    const data =
        error instanceof HttpError
            ? error.data
            : (error as { response?: { data?: unknown } } | null)?.response?.data;
    if (!data || typeof data !== 'object') return undefined;
    const { errorCode, code } = data as { errorCode?: unknown; code?: unknown };
    const value = typeof errorCode === 'string' ? errorCode : typeof code === 'string' ? code : undefined;
    return value?.trim() || undefined;
}

/**
 * Mensaje para mostrar de un error de la API: el texto del código si se
 * conoce; si no, el mensaje del backend; si no, `fallback`.
 */
export function apiErrorMessage(error: unknown, fallback = 'Ocurrió un error inesperado. Inténtalo nuevamente.'): string {
    const code = apiErrorCodeOf(error);
    if (code && API_ERROR_MESSAGES[code]) return API_ERROR_MESSAGES[code];
    if (error instanceof Error && error.message) {
        const legacy = LEGACY_MESSAGES.find(({ pattern }) => pattern.test(error.message));
        return legacy ? legacy.message : error.message;
    }
    return fallback;
}
