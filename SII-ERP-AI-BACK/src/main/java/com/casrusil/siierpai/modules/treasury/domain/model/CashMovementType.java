package com.casrusil.siierpai.modules.treasury.domain.model;

import java.math.BigDecimal;
import java.util.Locale;

/**
 * Naturaleza de un movimiento de caja, que decide su asiento.
 *
 * <ul>
 * <li>{@link #TRASPASO_BANCO}: dinero que se mueve entre el banco y la caja (p. ej. el
 * aporte a caja chica). No es ingreso ni gasto: D Caja / H Banco si entra a la caja
 * (monto positivo) o D Banco / H Caja si se deposita en el banco (monto negativo).</li>
 * <li>{@link #INGRESO}: entrada de dinero cuya naturaleza el contador clasifica después:
 * D Caja / H 4299 Ingresos por clasificar (o la cuenta de la categoría, si viene una
 * específica como SALES).</li>
 * <li>{@link #EGRESO}: salida de dinero: D 5299 Gastos por clasificar (o la cuenta de la
 * categoría) / H Caja.</li>
 * </ul>
 */
public enum CashMovementType {
    TRASPASO_BANCO,
    INGRESO,
    EGRESO;

    /**
     * Tipo pedido o, si no viene (clientes anteriores al campo), el que corresponde al
     * signo del monto: positivo = ingreso, negativo = egreso.
     *
     * @throws IllegalArgumentException si el nombre no existe o no calza con el signo
     */
    public static CashMovementType resolve(String requested, BigDecimal amount) {
        if (amount == null || amount.signum() == 0) {
            throw new IllegalArgumentException("El monto del movimiento de caja no puede ser cero.");
        }
        if (requested == null || requested.isBlank()) {
            return amount.signum() > 0 ? INGRESO : EGRESO;
        }
        CashMovementType type;
        try {
            type = valueOf(requested.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Tipo de movimiento de caja desconocido: " + requested
                    + ". Usa TRASPASO_BANCO, INGRESO o EGRESO.");
        }
        if (type == INGRESO && amount.signum() < 0) {
            throw new IllegalArgumentException("Un INGRESO debe tener monto positivo.");
        }
        if (type == EGRESO && amount.signum() > 0) {
            throw new IllegalArgumentException("Un EGRESO debe tener monto negativo.");
        }
        return type;
    }
}
