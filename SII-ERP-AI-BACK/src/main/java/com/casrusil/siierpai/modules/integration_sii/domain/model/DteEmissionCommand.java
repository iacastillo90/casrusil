package com.casrusil.siierpai.modules.integration_sii.domain.model;

import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Datos para emitir un DTE. Los montos totales NO vienen del cliente: se
 * calculan en el servidor a partir de las líneas ({@code DteTotalsCalculator}).
 *
 * <p>
 * En boletas (39) el precio de cada línea es <b>bruto</b> (IVA incluido), como
 * indica el formato de boletas v4.2 del SII cuando no se informa IndMntNeto.
 * En los demás tipos el precio es neto.
 * </p>
 */
public record DteEmissionCommand(
        InvoiceType type,
        LocalDate fechaEmision,
        String rutReceptor,
        String razonSocialReceptor,
        String giroReceptor,
        String direccionReceptor,
        String comunaReceptor,
        List<Line> lines,
        List<DteReference> referencias,
        Integer indTraslado,
        Integer tipoDespacho,
        Integer formaPago) {

    public DteEmissionCommand {
        lines = lines == null ? List.of() : List.copyOf(lines);
        referencias = referencias == null ? List.of() : List.copyOf(referencias);
    }

    /**
     * Línea de detalle.
     *
     * @param exento {@code true} si la línea es exenta o no afecta (IndExe=1)
     */
    public record Line(String nombre, String codigo, BigDecimal cantidad, BigDecimal precioUnitario,
            String unidad, boolean exento) {
    }
}
