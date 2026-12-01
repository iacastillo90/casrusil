package com.casrusil.siierpai.modules.invoicing.application.idempotency;

/**
 * Clave {@code Idempotency-Key} de la petición HTTP en curso, para la
 * creación de documentos. La fija un filtro web solo en
 * {@code POST /api/v1/invoices} y se limpia al terminar la petición.
 *
 * <p>
 * Se usa un holder (como {@code CompanyContext}) para no modificar el
 * controlador de facturas, que está fuera de los paths de esta ronda. Lo ideal
 * es que el controlador lea el encabezado y lo pase explícitamente.
 * </p>
 */
public final class IdempotencyKeyHolder {

    private static final ThreadLocal<String> KEY = new ThreadLocal<>();

    private IdempotencyKeyHolder() {
    }

    public static void set(String key) {
        KEY.set(key);
    }

    public static String get() {
        return KEY.get();
    }

    public static void clear() {
        KEY.remove();
    }
}
