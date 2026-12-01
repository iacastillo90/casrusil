package com.casrusil.siierpai.modules.integration_sii.infrastructure.adapter.in.rest.dto;

import com.casrusil.siierpai.modules.integration_sii.domain.model.DteEmissionCommand;
import com.casrusil.siierpai.modules.integration_sii.domain.model.DteReference;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Cuerpo de {@code POST /api/v1/sii/dte/emit}. No lleva montos totales: el
 * servidor los calcula desde las líneas. Tampoco lleva empresa: sale del JWT.
 *
 * <p>
 * En boletas (39) {@code precioUnitario} es bruto (IVA incluido); en los demás
 * tipos es neto.
 * </p>
 */
public record DteEmissionRequest(
        @NotNull Integer tipoDte,
        LocalDate fechaEmision,
        Receptor receptor,
        List<Linea> lineas,
        List<Referencia> referencias,
        Integer indTraslado,
        Integer tipoDespacho,
        Integer formaPago) {

    public record Receptor(String rut, String razonSocial, String giro, String direccion, String comuna) {
    }

    public record Linea(String nombre, String codigo, BigDecimal cantidad, BigDecimal precioUnitario,
            String unidad, Boolean exento) {
    }

    /** codRef: 1 anula, 2 corrige texto, 3 corrige montos. */
    public record Referencia(String tipoDocumento, String folio, LocalDate fecha, Integer codRef, String razon) {
    }

    public DteEmissionCommand toCommand() {
        InvoiceType type;
        try {
            type = InvoiceType.fromCode(tipoDte);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Tipo de documento no soportado: " + tipoDte);
        }
        Receptor r = receptor != null ? receptor : new Receptor(null, null, null, null, null);
        List<DteEmissionCommand.Line> lines = lineas == null ? List.of() : lineas.stream()
                .map(l -> l == null ? null : new DteEmissionCommand.Line(l.nombre(), l.codigo(), l.cantidad(),
                        l.precioUnitario(), l.unidad(), Boolean.TRUE.equals(l.exento())))
                .toList();
        List<DteReference> refs = referencias == null ? List.of() : referencias.stream()
                .map(ref -> ref == null ? null : new DteReference(ref.tipoDocumento(), ref.folio(), ref.fecha(),
                        ref.codRef(), ref.razon()))
                .toList();
        return new DteEmissionCommand(type, fechaEmision, r.rut(), r.razonSocial(), r.giro(), r.direccion(),
                r.comuna(), lines, refs, indTraslado, tipoDespacho, formaPago);
    }
}
