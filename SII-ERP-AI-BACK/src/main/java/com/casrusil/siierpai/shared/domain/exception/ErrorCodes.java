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

    // Reclasificación de 4299 Ingresos por clasificar / 5299 Gastos por clasificar (H3)
    /** La fecha del asiento de reclasificación cae en un período cerrado. */
    public static final String RECLASSIFICATION_PERIOD_CLOSED = "RECLASSIFICATION_PERIOD_CLOSED";
    /** El monto a reclasificar supera lo pendiente del movimiento. */
    public static final String RECLASSIFICATION_EXCEEDS_PENDING = "RECLASSIFICATION_EXCEEDS_PENDING";
    /** Monto nulo, cero o negativo. */
    public static final String RECLASSIFICATION_INVALID_AMOUNT = "RECLASSIFICATION_INVALID_AMOUNT";
    /** La cuenta destino no existe en la empresa, está inactiva o es una cuenta "por clasificar". */
    public static final String RECLASSIFICATION_INVALID_TARGET = "RECLASSIFICATION_INVALID_TARGET";
    /** El asiento no tiene saldo pendiente en 4299/5299 (o ya se reclasificó entero). */
    public static final String RECLASSIFICATION_NOT_PENDING = "RECLASSIFICATION_NOT_PENDING";
    /** Se pidió reversar algo que no es una reclasificación vigente. */
    public static final String RECLASSIFICATION_NOT_REVERSIBLE = "RECLASSIFICATION_NOT_REVERSIBLE";

    // Certificado digital del firmante (D8). El titular es siempre una persona natural.
    /** El archivo no es un PKCS#12 (.p12/.pfx) legible o no trae clave privada. */
    public static final String CERTIFICATE_INVALID_FILE = "CERTIFICATE_INVALID_FILE";
    /** Falta la contraseña del certificado. */
    public static final String CERTIFICATE_PASSWORD_REQUIRED = "CERTIFICATE_PASSWORD_REQUIRED";
    /** La contraseña no abre el PKCS#12. */
    public static final String CERTIFICATE_WRONG_PASSWORD = "CERTIFICATE_WRONG_PASSWORD";
    /** El certificado ya venció. */
    public static final String CERTIFICATE_EXPIRED = "CERTIFICATE_EXPIRED";
    /** El certificado todavía no entra en vigencia. */
    public static final String CERTIFICATE_NOT_YET_VALID = "CERTIFICATE_NOT_YET_VALID";
    /** El certificado no trae un RUT de titular legible (o su dígito verificador no cuadra). */
    public static final String CERTIFICATE_RUT_UNREADABLE = "CERTIFICATE_RUT_UNREADABLE";
    /** El titular tiene RUT de persona jurídica distinta de la empresa: debe ser una persona natural. */
    public static final String CERTIFICATE_HOLDER_NOT_NATURAL_PERSON = "CERTIFICATE_HOLDER_NOT_NATURAL_PERSON";
    /** La empresa de la sesión no tiene certificado cargado (ni hay uno de respaldo habilitado). */
    public static final String CERTIFICATE_NOT_FOUND = "CERTIFICATE_NOT_FOUND";
    /** El certificado guardado no se pudo abrir (dato corrupto o de otra clave de cifrado). */
    public static final String CERTIFICATE_STORED_UNREADABLE = "CERTIFICATE_STORED_UNREADABLE";
    /** Upload SII STATUS 1: el RUT que envía (firmante) no tiene permiso para enviar por la empresa. */
    public static final String SII_SENDER_NOT_AUTHORIZED = "SII_SENDER_NOT_AUTHORIZED";
    /** Upload SII STATUS 6: la empresa no está autorizada a enviar documentos electrónicos. */
    public static final String SII_COMPANY_NOT_AUTHORIZED = "SII_COMPANY_NOT_AUTHORIZED";
    /** Upload SII con otro STATUS distinto de 0 (tamaño, esquema, firma, sistema bloqueado, error interno). */
    public static final String SII_UPLOAD_REJECTED = "SII_UPLOAD_REJECTED";

    // Factura desde cotización (D12)
    /** El borrador de factura ya se emitió: no se puede emitir dos veces. */
    public static final String INVOICE_DRAFT_ALREADY_EMITTED = "INVOICE_DRAFT_ALREADY_EMITTED";
    /** El borrador de factura se descartó. */
    public static final String INVOICE_DRAFT_DISCARDED = "INVOICE_DRAFT_DISCARDED";
    /** El tipo de documento emitido no corresponde a las líneas (34 solo si todas son exentas). */
    public static final String INVOICE_DRAFT_TYPE_MISMATCH = "INVOICE_DRAFT_TYPE_MISMATCH";

    // Empresa
    public static final String COMPANY_NOT_FOUND = "COMPANY_NOT_FOUND";

    private ErrorCodes() {
    }
}
