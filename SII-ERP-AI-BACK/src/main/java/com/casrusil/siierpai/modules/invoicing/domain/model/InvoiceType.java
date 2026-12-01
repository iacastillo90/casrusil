package com.casrusil.siierpai.modules.invoicing.domain.model;

/**
 * Tipos de Documentos Tributarios Electrónicos (DTE) soportados por el SII de
 * Chile.
 * 
 * <p>
 * Cada tipo de DTE tiene un código numérico oficial asignado por el SII.
 * Este enum mapea los códigos a nombres descriptivos y facilita la validación.
 * 
 * <h2>Tipos principales:</h2>
 * <ul>
 * <li><b>33</b> - Factura Electrónica (con IVA)</li>
 * <li><b>34</b> - Factura Exenta (sin IVA)</li>
 * <li><b>39</b> - Boleta Electrónica (afecta)</li>
 * <li><b>41</b> - Boleta Exenta Electrónica</li>
 * <li><b>56</b> - Nota de Débito</li>
 * <li><b>61</b> - Nota de Crédito</li>
 * <li><b>52</b> - Guía de Despacho</li>
 * <li><b>110-112</b> - Documentos de exportación</li>
 * </ul>
 * 
 * <h2>Uso:</h2>
 * 
 * <pre>{@code
 * InvoiceType type = InvoiceType.FACTURA_ELECTRONICA;
 * int code = type.getCode(); // 33
 * InvoiceType fromCode = InvoiceType.fromCode(33);
 * }</pre>
 * 
 * @see com.casrusil.siierpai.modules.invoicing.domain.model.Invoice
 * @since 1.0
 */
public enum InvoiceType {
    /** Factura Electrónica (33) */
    FACTURA_ELECTRONICA(33, "Factura Electrónica"),
    /** Factura No Afecta o Exenta Electrónica (34) */
    FACTURA_NO_AFECTA_O_EXENTA_ELECTRONICA(34, "Factura Exenta"),
    /** Boleta Electrónica afecta (39). Antes estaba mal codificada como 58. */
    BOLETA_ELECTRONICA(39, "Boleta Electrónica"),
    /** Boleta No Afecta o Exenta Electrónica (41) */
    BOLETA_EXENTA_ELECTRONICA(41, "Boleta Exenta"),
    /** Liquidación Factura Electrónica (43) */
    LIQUIDACION_FACTURA_ELECTRONICA(43, "Liquidación Factura"),
    /** Factura de Compra Electrónica (46) */
    FACTURA_COMPRA_ELECTRONICA(46, "Factura de Compra"),
    /** Guía de Despacho Electrónica (52) */
    GUIA_DESPACHO_ELECTRONICA(52, "Guía de Despacho"),
    /** Nota de Débito Electrónica (56) */
    NOTA_DEBITO_ELECTRONICA(56, "Nota de Débito"),
    /** Nota de Crédito Electrónica (61) */
    NOTA_CREDITO_ELECTRONICA(61, "Nota de Crédito"),
    /** Factura de Exportación Electrónica (110) */
    FACTURA_EXPORTACION_ELECTRONICA(110, "Factura Exportación"),
    /** Nota de Débito de Exportación Electrónica (111) */
    NOTA_DEBITO_EXPORTACION_ELECTRONICA(111, "Nota Débito Exp."),
    /** Nota de Crédito de Exportación Electrónica (112) */
    NOTA_CREDITO_EXPORTACION_ELECTRONICA(112, "Nota Crédito Exp.");

    private final int code;
    private final String description;

    InvoiceType(int code, String description) {
        this.code = code;
        this.description = description;
    }

    public int getCode() {
        return code;
    }

    public String getDescription() {
        return description;
    }

    /**
     * Obtiene el tipo de factura a partir de su código numérico.
     *
     * @param code El código del tipo de documento.
     * @return El InvoiceType correspondiente.
     * @throws IllegalArgumentException si el código no es válido.
     */
    public static InvoiceType fromCode(int code) {
        if (code == LEGACY_BOLETA_CODE) {
            // Filas antiguas guardadas por el listener POS con el código 58, que no
            // es un tipo de boleta del SII. Se leen como boleta afecta (39).
            return BOLETA_ELECTRONICA;
        }
        for (InvoiceType type : values()) {
            if (type.code == code) {
                return type;
            }
        }
        throw new IllegalArgumentException("Invalid InvoiceType code: " + code);
    }

    /** Código con el que se guardaron boletas antes de corregir el enum. */
    static final int LEGACY_BOLETA_CODE = 58;

    /** Boletas (39/41): formato, sobre y servicio de envío propios del SII. */
    public boolean isBoleta() {
        return this == BOLETA_ELECTRONICA || this == BOLETA_EXENTA_ELECTRONICA;
    }

    /** Documentos en que todos los montos son exentos (34 y 41). */
    public boolean isExento() {
        return this == FACTURA_NO_AFECTA_O_EXENTA_ELECTRONICA || this == BOLETA_EXENTA_ELECTRONICA;
    }

    /** Notas de crédito y débito: exigen bloque Referencia al documento original. */
    public boolean requiresReference() {
        return this == NOTA_CREDITO_ELECTRONICA || this == NOTA_DEBITO_ELECTRONICA
                || this == NOTA_CREDITO_EXPORTACION_ELECTRONICA || this == NOTA_DEBITO_EXPORTACION_ELECTRONICA;
    }

    /** Documentos de exportación (110, 111, 112). */
    public boolean isExport() {
        return this == FACTURA_EXPORTACION_ELECTRONICA || this == NOTA_DEBITO_EXPORTACION_ELECTRONICA
                || this == NOTA_CREDITO_EXPORTACION_ELECTRONICA;
    }
}
