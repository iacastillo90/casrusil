package com.casrusil.siierpai.modules.invoicing.infrastructure.pdf;

import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Datos de la representación impresa de un DTE.
 *
 * @param emisor      datos del emisor tomados del perfil de la empresa
 * @param montoExento monto exento del documento
 * @param referencias documentos referenciados (notas de crédito/débito)
 * @param indTraslado indicador de traslado de la guía de despacho
 * @param resolucion  texto "Res. N° X de AAAA" o {@code null} si no está configurada
 * @param tedImage    código PDF417 del timbre (PNG)
 */
public record DtePdfData(
        Invoice invoice,
        Emisor emisor,
        String giroReceptor,
        String direccionReceptor,
        String comunaReceptor,
        BigDecimal montoExento,
        List<Referencia> referencias,
        Integer indTraslado,
        String resolucion,
        byte[] tedImage) {

    public DtePdfData {
        referencias = referencias == null ? List.of() : List.copyOf(referencias);
        montoExento = montoExento == null ? BigDecimal.ZERO : montoExento;
    }

    public record Emisor(String razonSocial, String giro, String direccion, String comuna) {
    }

    public record Referencia(String tipoDocumento, String folio, LocalDate fecha, Integer codRef, String razon) {
    }
}
