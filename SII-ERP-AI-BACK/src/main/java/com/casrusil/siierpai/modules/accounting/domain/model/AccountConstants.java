package com.casrusil.siierpai.modules.accounting.domain.model;

/**
 * Códigos de las cuentas que el sistema usa al contabilizar automáticamente.
 *
 * <p>Todos existen en el plan de cuentas que crea {@code ChileanChartOfAccountsSeeder} (formato de
 * seis dígitos: clase, grupo, subgrupo y cuenta). Antes estas constantes usaban otro formato
 * ("1.1.05.001"), distinto del plan sembrado y del que lee el F29, así que los asientos de
 * facturas no aparecían en el formulario o fallaban por cuenta inexistente.
 */
public final class AccountConstants {

    // ========== ACTIVOS ==========
    public static final String CAJA = "110101";
    public static final String BANCO = "110201";
    public static final String EXISTENCIAS = "110301";
    public static final String EXISTENCIAS_POR_CLASIFICAR = "110399";
    public static final String CLIENTES_NACIONALES = "110501";
    public static final String CLIENTES_CARGA = "110502";
    public static final String IVA_CREDITO = "110801";
    public static final String ACTIVO_FIJO = "120101";
    public static final String DEPRECIACION_ACUMULADA = "120901";

    // ========== PASIVOS ==========
    public static final String PROVEEDORES_NACIONALES = "210101";
    public static final String PROVEEDORES_ENERGIA = "210102";
    public static final String IVA_DEBITO = "210401";
    public static final String RETENCIONES_SEGUNDA_CATEGORIA = "210501";
    public static final String PROVISION_VACACIONES = "210601";
    public static final String PROVISION_GRATIFICACIONES = "210602";

    // ========== PATRIMONIO ==========
    public static final String CAPITAL_PAGADO = "310101";
    public static final String UTILIDAD_DEL_EJERCICIO = "3302";

    // ========== INGRESOS ==========
    public static final String VENTAS_NACIONALES = "410101";
    public static final String VENTAS_EXENTAS = "410102";
    public static final String INGRESOS_CARGA = "410103";
    public static final String OTROS_INGRESOS = "420101";

    // ========== COSTOS Y GASTOS ==========
    public static final String COSTO_VENTAS = "510101";
    public static final String COSTO_ENERGIA = "510201";
    public static final String SUELDOS = "520101";
    public static final String DEPRECIACION_DEL_EJERCICIO = "520501";
    public static final String GASTOS_GENERALES = "520901";
    public static final String GASTOS_POR_CLASIFICAR = "599999";

    private AccountConstants() {
        // Clase de constantes, no instanciable
    }
}
