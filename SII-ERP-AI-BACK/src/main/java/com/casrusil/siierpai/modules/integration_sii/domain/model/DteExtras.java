package com.casrusil.siierpai.modules.integration_sii.domain.model;

import java.math.BigDecimal;
import java.util.List;

/**
 * Datos del DTE que el agregado {@code Invoice} no guarda (receptor completo,
 * referencias, traslado, líneas exentas y monto exento). Se persisten junto a
 * la emisión ({@link DteEmission}) para poder regenerar el XML y el PDF.
 */
public record DteExtras(
        String giroReceptor,
        String direccionReceptor,
        String comunaReceptor,
        List<DteReference> referencias,
        Integer indTraslado,
        Integer tipoDespacho,
        Integer formaPago,
        List<Boolean> lineasExentas,
        BigDecimal montoExento) {

    public DteExtras {
        referencias = referencias == null ? List.of() : List.copyOf(referencias);
        lineasExentas = lineasExentas == null ? List.of() : List.copyOf(lineasExentas);
        montoExento = montoExento == null ? BigDecimal.ZERO : montoExento;
    }

    /** Sin datos extra: documentos creados antes de este flujo. */
    public static DteExtras empty() {
        return new DteExtras(null, null, null, List.of(), null, null, null, List.of(), BigDecimal.ZERO);
    }

    public boolean isLineExempt(int index) {
        return index >= 0 && index < lineasExentas.size() && Boolean.TRUE.equals(lineasExentas.get(index));
    }
}
