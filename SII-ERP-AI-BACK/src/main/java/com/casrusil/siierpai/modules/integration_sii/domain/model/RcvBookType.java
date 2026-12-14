package com.casrusil.siierpai.modules.integration_sii.domain.model;

/**
 * Libro del Registro de Compras y Ventas (RCV) del que viene un documento.
 *
 * <p>
 * Es lo único que distingue una compra de una venta en lo que entrega el SII: las
 * columnas de cada fila ({@link RcvData}) son las mismas en los dos libros. En el libro
 * de compras el RUT y la razón social de la fila son los del proveedor (emisor); en el
 * de ventas, los del cliente (receptor), igual que en el CSV del RCV. El emisor de una
 * venta es la propia empresa.
 *
 * <p>
 * Los nombres siguen la operación que se le pide al SII ({@code COMPRA}/{@code VENTA}).
 */
public enum RcvBookType {
    COMPRA,
    VENTA
}
