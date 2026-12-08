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
 */
@Component
public class InvoiceDueDatePolicy {

    public static final int LEGAL_PAYMENT_TERM_DAYS = 30;
    public static final String SOURCE_DOCUMENT = "DOCUMENTO";
    public static final String SOURCE_PAYMENT_TERM = "PLAZO_LEGAL_30_DIAS";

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
        LocalDate issued = invoice.getDate() != null ? invoice.getDate() : fallback;
        if (issued == null) {
            return invoice.getDueDate() == null ? null : new DueDate(invoice.getDueDate(), SOURCE_DOCUMENT);
        }
        if (invoice.getDueDate() != null && invoice.getDueDate().isAfter(issued)) {
            return new DueDate(invoice.getDueDate(), SOURCE_DOCUMENT);
        }
        String source = paymentTermDays == LEGAL_PAYMENT_TERM_DAYS ? SOURCE_PAYMENT_TERM
                : "PLAZO_CONFIGURADO_" + paymentTermDays + "_DIAS";
        return new DueDate(issued.plusDays(paymentTermDays), source);
    }

    public LocalDate dueDate(Invoice invoice) {
        DueDate due = resolve(invoice, null);
        return due == null ? null : due.date();
    }
}
