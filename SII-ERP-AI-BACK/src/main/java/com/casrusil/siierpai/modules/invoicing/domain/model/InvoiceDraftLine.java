package com.casrusil.siierpai.modules.invoicing.domain.model;

import com.casrusil.siierpai.modules.invoicing.domain.exception.InvalidInvoiceException;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Línea de un borrador de factura (D12). El precio unitario es NETO: se hereda de la
 * cotización tal cual, sin reconvertir.
 *
 * @param lineNumber  orden en el documento, desde 1
 * @param description descripción del ítem
 * @param quantity    cantidad
 * @param unitPrice   precio unitario neto
 * @param amount      cantidad × precio, redondeado a pesos
 * @param exempt      {@code true} si la línea es exenta o no afecta de IVA
 */
public record InvoiceDraftLine(int lineNumber, String description, BigDecimal quantity, BigDecimal unitPrice,
        BigDecimal amount, boolean exempt) {

    public InvoiceDraftLine {
        if (lineNumber <= 0) {
            throw new InvalidInvoiceException("El número de línea debe ser mayor que cero");
        }
        if (description == null || description.isBlank()) {
            throw new InvalidInvoiceException("La descripción de la línea es obligatoria");
        }
        if (quantity == null || quantity.signum() <= 0) {
            throw new InvalidInvoiceException("La cantidad de la línea debe ser mayor que cero");
        }
        if (unitPrice == null || unitPrice.signum() < 0) {
            throw new InvalidInvoiceException("El precio de la línea no puede ser negativo");
        }
    }

    /** Crea la línea calculando el monto (cantidad × precio, en pesos). */
    public static InvoiceDraftLine of(int lineNumber, String description, BigDecimal quantity, BigDecimal unitPrice,
            boolean exempt) {
        BigDecimal amount = quantity == null || unitPrice == null
                ? null
                : quantity.multiply(unitPrice).setScale(0, RoundingMode.HALF_UP);
        return new InvoiceDraftLine(lineNumber, description, quantity, unitPrice, amount, exempt);
    }
}
