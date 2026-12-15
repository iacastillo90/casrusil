package com.casrusil.siierpai.modules.accounting.application.service;

import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

/**
 * Vencimiento de una factura, el mismo para cuentas corrientes y tesorería.
 *
 * <ul>
 * <li>Si el documento trae vencimiento posterior a la emisión (p. ej. {@code FchVenc}
 * del DTE), ese.</li>
 * <li>Si no (el modelo guarda vencimiento = emisión cuando no viene), la emisión más
 * el plazo de pago configurado en {@code app.cuentas.plazo-pago-dias}. Por omisión
 * 30 días corridos, el plazo legal máximo (Ley 19.983, modificada por la Ley 21.131).</li>
 * </ul>
 *
 * <p>B28 (auditoría v5): la tesorería tomaba el vencimiento igual a la emisión y daba
 * por vencidas todas las facturas del mes.</p>
 *
 * <p>B33 (auditoría v6): además se aplica al guardar ({@link #assign(Invoice)}, desde el
 * adaptador de persistencia), así que toda factura nueva —emitida, importada del RCV o
 * de compra— queda con su vencimiento real y su fuente en {@code invoices.due_date_source}.
 * Las anteriores las recalcula {@code V19__vencimiento_facturas.sql}.</p>
 *
 * <p>B35 (auditoría v7): las boletas (39 y 41) se pagan en el acto, así que sin
 * vencimiento del documento vencen el día de emisión, con fuente {@link #SOURCE_CASH}.
 * Antes {@link #assign(Invoice)} no las distinguía y la boleta del POS quedaba con
 * emisión + 30. Las ya guardadas así las corrige {@code V26__vencimiento_boletas_contado.sql}.</p>
 */
@Component
public class InvoiceDueDatePolicy {

    public static final int LEGAL_PAYMENT_TERM_DAYS = 30;
    public static final String SOURCE_DOCUMENT = "DOCUMENTO";
    public static final String SOURCE_PAYMENT_TERM = "PLAZO_LEGAL_30_DIAS";
    /** Venta pagada en el acto (POS): vence el día de emisión. */
    public static final String SOURCE_CASH = "CONTADO";

    private final int paymentTermDays;

    public InvoiceDueDatePolicy(@Value("${app.cuentas.plazo-pago-dias:30}") int paymentTermDays) {
        if (paymentTermDays < 0) {
            throw new IllegalArgumentException("app.cuentas.plazo-pago-dias no puede ser negativo");
        }
        this.paymentTermDays = paymentTermDays;
    }

    /** Política con el plazo legal de 30 días (tests y llamadas fuera de Spring). */
    public static InvoiceDueDatePolicy legal() {
        return new InvoiceDueDatePolicy(LEGAL_PAYMENT_TERM_DAYS);
    }

    public int paymentTermDays() {
        return paymentTermDays;
    }

    public record DueDate(LocalDate date, String source) {
    }

    /**
     * @param invoice  documento
     * @param fallback fecha a usar como emisión si el documento no la trae (p. ej. la del asiento)
     * @return vencimiento y de dónde sale; {@code null} si no hay ninguna fecha
     */
    public DueDate resolve(Invoice invoice, LocalDate fallback) {
        if (invoice.getDueDate() != null && invoice.getDueDateSource() != null) {
            // Ya asignado al guardar (B33): se respeta, aunque luego cambie el plazo configurado.
            return new DueDate(invoice.getDueDate(), invoice.getDueDateSource());
        }
        LocalDate issued = invoice.getDate() != null ? invoice.getDate() : fallback;
        if (issued == null) {
            return invoice.getDueDate() == null ? null : new DueDate(invoice.getDueDate(), SOURCE_DOCUMENT);
        }
        if (invoice.getDueDate() != null && invoice.getDueDate().isAfter(issued)) {
            return new DueDate(invoice.getDueDate(), SOURCE_DOCUMENT);
        }
        if (isCashDocument(invoice)) {
            return new DueDate(issued, SOURCE_CASH);
        }
        return new DueDate(issued.plusDays(paymentTermDays), termSource());
    }

    private String termSource() {
        return paymentTermDays == LEGAL_PAYMENT_TERM_DAYS ? SOURCE_PAYMENT_TERM
                : "PLAZO_CONFIGURADO_" + paymentTermDays + "_DIAS";
    }

    /**
     * Vencimiento que se guarda con una factura nueva o modificada (B33).
     *
     * <ul>
     * <li>Con fuente ya asignada: sin cambios.</li>
     * <li>Con vencimiento informado por el documento (no anterior a la emisión): ese, con
     * fuente {@link #SOURCE_DOCUMENT}. Un vencimiento igual a la emisión es válido (contado).</li>
     * <li>Boleta (39/41) sin vencimiento posterior a la emisión: la emisión, con fuente
     * {@link #SOURCE_CASH} (B35).</li>
     * <li>Resto sin vencimiento: emisión + plazo configurado.</li>
     * </ul>
     *
     * @return la misma factura o una copia con vencimiento y fuente
     */
    public Invoice assign(Invoice invoice) {
        if (invoice.getDueDateSource() != null && invoice.getDueDate() != null) {
            return invoice;
        }
        LocalDate issued = invoice.getDate();
        LocalDate due = invoice.getDueDate();
        if (isCashDocument(invoice) && issued != null && (due == null || !due.isAfter(issued))) {
            return invoice.withDueDate(issued, SOURCE_CASH);
        }
        if (due != null && (issued == null || !due.isBefore(issued))) {
            return invoice.withDueDate(due, SOURCE_DOCUMENT);
        }
        if (issued == null) {
            return invoice;
        }
        return invoice.withDueDate(issued.plusDays(paymentTermDays), termSource());
    }

    /** Boletas (39/41): se pagan en el acto, no son cuentas por cobrar con plazo. */
    private static boolean isCashDocument(Invoice invoice) {
        return invoice.getType() != null && invoice.getType().isBoleta();
    }

    public LocalDate dueDate(Invoice invoice) {
        DueDate due = resolve(invoice, null);
        return due == null ? null : due.date();
    }
}
