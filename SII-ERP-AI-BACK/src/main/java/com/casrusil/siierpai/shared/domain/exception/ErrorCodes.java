package com.casrusil.siierpai.shared.domain.exception;

/**
 * Códigos de error estables que devuelve la API en {@code ErrorResponse.errorCode}.
 *
 * <p>El front traduce por código, no por texto: el mensaje en español puede cambiar,
 * el código no. Para agregar uno nuevo, sumarlo aquí y en el mapa de traducciones del
 * front.</p>
 */
public final class ErrorCodes {

    // Genéricos (GlobalExceptionHandler)
    public static final String RESOURCE_NOT_FOUND = "RESOURCE_NOT_FOUND";
    public static final String DOMAIN_ERROR = "DOMAIN_ERROR";
    public static final String UNPROCESSABLE_ENTITY = "UNPROCESSABLE_ENTITY";
    public static final String INVALID_ARGUMENT = "INVALID_ARGUMENT";
    public static final String INVALID_STATE = "INVALID_STATE";
    public static final String ACCESS_DENIED = "ACCESS_DENIED";
    public static final String AUTHENTICATION_FAILED = "AUTHENTICATION_FAILED";
    public static final String VALIDATION_ERROR = "VALIDATION_ERROR";
    public static final String MALFORMED_REQUEST = "MALFORMED_REQUEST";
    public static final String INTERNAL_ERROR = "INTERNAL_ERROR";
    /** Demasiadas solicitudes de login/registro en un minuto (RateLimitFilter). */
    public static final String RATE_LIMITED = "RATE_LIMITED";

    // Pagos de facturas (B32)
    /** El monto del pago supera el saldo pendiente de la factura. */
    public static final String PAYMENT_EXCEEDS_BALANCE = "PAYMENT_EXCEEDS_BALANCE";
    /** La factura no tiene asiento contable (p. ej. emitida y aún no aceptada por el SII). */
    public static final String PAYMENT_INVOICE_NOT_POSTED = "PAYMENT_INVOICE_NOT_POSTED";
    /** La fecha del pago cae en un período cerrado. */
    public static final String PAYMENT_PERIOD_CLOSED = "PAYMENT_PERIOD_CLOSED";
    /** Monto del pago nulo, cero o negativo. */
    public static final String PAYMENT_INVALID_AMOUNT = "PAYMENT_INVALID_AMOUNT";

    // SII (F35)
    /** La empresa no tiene sesión (token) con el SII: falta autenticarse con el certificado. */
    public static final String SII_TOKEN_MISSING = "SII_TOKEN_MISSING";

    // Empresa
    public static final String COMPANY_NOT_FOUND = "COMPANY_NOT_FOUND";

    private ErrorCodes() {
    }
}
