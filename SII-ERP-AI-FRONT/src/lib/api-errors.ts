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
