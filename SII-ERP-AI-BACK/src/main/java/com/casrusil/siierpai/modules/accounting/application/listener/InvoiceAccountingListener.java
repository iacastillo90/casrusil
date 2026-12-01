package com.casrusil.siierpai.modules.accounting.application.listener;

import com.casrusil.siierpai.modules.accounting.application.service.DocumentAccountingService;
import com.casrusil.siierpai.modules.accounting.application.service.DocumentAccountingService.Trigger;
import com.casrusil.siierpai.modules.invoicing.domain.event.InvoiceCreatedEvent;
import com.casrusil.siierpai.modules.invoicing.domain.event.InvoiceSiiAcceptedEvent;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Conecta los eventos de facturación con la contabilidad.
 *
 * <ul>
 * <li>{@link InvoiceCreatedEvent}: compras y ventas importadas (RCV/CSV) se
 * contabilizan al registrarse. Las ventas emitidas por la empresa se ignoran
 * aquí.</li>
 * <li>{@link InvoiceSiiAcceptedEvent}: la venta emitida se contabiliza cuando
 * el SII la acepta (decisión B-13), con fecha contable = fecha de emisión.</li>
 * </ul>
 *
 * <p>Se ejecuta en la misma transacción que registra el documento: si el
 * asiento no puede crearse, el documento tampoco queda registrado (nunca una
 * compra sin asiento). La regla está en {@link DocumentAccountingService}.</p>
 */
@Component
public class InvoiceAccountingListener {

    private final DocumentAccountingService documentAccountingService;
    private final InvoiceRepository invoiceRepository;

    public InvoiceAccountingListener(DocumentAccountingService documentAccountingService,
            InvoiceRepository invoiceRepository) {
        this.documentAccountingService = documentAccountingService;
        this.invoiceRepository = invoiceRepository;
    }

    @EventListener
    public void onInvoiceRegistered(InvoiceCreatedEvent event) {
        documentAccountingService.account(event.invoice(), Trigger.REGISTERED);
    }

    @EventListener
    public void onInvoiceAccepted(InvoiceSiiAcceptedEvent event) {
        // Relee la factura para contabilizar los montos persistidos.
        Invoice invoice = invoiceRepository.findById(event.invoice().getId()).orElse(event.invoice());
        documentAccountingService.account(invoice, Trigger.SII_ACCEPTED);
    }
}
