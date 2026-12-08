package com.casrusil.siierpai.modules.accounting.domain.model;

/**
 * Códigos de cuentas contables usados por los asientos automáticos.
 *
 * <p>Desde {@code V3__unificar_plan_cuentas.sql} el plan oficial es el
 * <b>detallado de 6 dígitos</b> que siembra {@code ChileanChartOfAccountsSeeder}.
 * Antes estas constantes apuntaban al plan canónico con puntos
 * ({@code 1.1.08.001}), que V3 eliminó: en una empresa nueva el asiento fallaba
 * con "Account with code … does not exist". Todas las cuentas de esta clase
 * existen en el seeder.</p>
 */
public final class AccountConstants {

    // ========== ACTIVOS ==========
    public static final String CAJA = "110101";
    public static final String BANCO = "110201";
    public static final String EXISTENCIAS = "110301";
    public static final String EXISTENCIAS_POR_CLASIFICAR = "110399";
    public static final String CLIENTES_NACIONALES = "110501";
    public static final String IVA_CREDITO = "110801";
    /** IVA de compras de uso común (art. 23 N°3 Ley IVA): se usa con factor de proporcionalidad. */
    public static final String IVA_CREDITO_USO_COMUN = "110802";
    public static final String ACTIVO_FIJO = "150101";

    // ========== PASIVOS ==========
    public static final String PROVEEDORES_NACIONALES = "210101";
    public static final String PROVEEDORES_ENERGIA = "210105";
    /** Facturas por recibir: mercadería recibida (OC) cuya factura del proveedor aún no llega. */
    public static final String FACTURAS_POR_RECIBIR = "210110";
    public static final String IVA_DEBITO = "210401";

    // ========== PATRIMONIO ==========
    public static final String UTILIDAD_EJERCICIO = "3302";

    // ========== INGRESOS ==========
    public static final String VENTAS_NACIONALES = "410101";
    public static final String VENTAS_EXENTAS = "410102";
    public static final String OTROS_INGRESOS = "4201";
    /**
     * Ingresos por clasificar: cuenta transitoria de los ingresos de caja sin naturaleza
     * definida. El contador la reclasifica con un asiento manual; no es ingreso
     * operacional ni se informa como tal en el estado de resultados.
     */
    public static final String INGRESOS_POR_CLASIFICAR = "4299";

    // ========== GASTOS ==========
    public static final String GASTOS_GENERALES = "5298";
    public static final String GASTOS_POR_CLASIFICAR = "5299";

    private AccountConstants() {
        // Clase de constantes, no instanciable
    }
}
