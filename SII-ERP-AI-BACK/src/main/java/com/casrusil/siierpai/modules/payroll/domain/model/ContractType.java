package com.casrusil.siierpai.modules.payroll.domain.model;

/**
 * Tipo de contrato, que define quién financia el Seguro de Cesantía (Ley 19.728, art. 5).
 */
public enum ContractType {
    /** Indefinido: trabajador 0,6% y empleador 2,4%. */
    INDEFINIDO,
    /** Plazo fijo, obra o faena: solo empleador, 3%. */
    PLAZO_FIJO;

    public static ContractType parse(String value) {
        if (value == null || value.isBlank()) {
            return INDEFINIDO;
        }
        String v = value.trim().toUpperCase().replace(' ', '_').replace('-', '_');
        return switch (v) {
            case "PLAZO_FIJO", "OBRA", "FAENA", "OBRA_O_FAENA" -> PLAZO_FIJO;
            default -> INDEFINIDO;
        };
    }
}
