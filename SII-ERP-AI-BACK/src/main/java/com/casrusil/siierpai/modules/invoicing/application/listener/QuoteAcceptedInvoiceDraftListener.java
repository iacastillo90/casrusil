package com.casrusil.siierpai.modules.invoicing.application.listener;

import com.casrusil.siierpai.modules.crm.domain.event.QuoteAcceptedEvent;
import com.casrusil.siierpai.modules.crm.domain.model.Quote;
import com.casrusil.siierpai.modules.invoicing.application.service.InvoiceDraftService;
import com.casrusil.siierpai.shared.domain.exception.ResourceNotFoundException;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import com.casrusil.siierpai.shared.infrastructure.context.TenantGuard;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * D12: al aceptar una cotización se crea un BORRADOR de factura (no se emite).
 *
 * <p>Escucha de forma síncrona, dentro de la transacción de {@code acceptQuote}: si el
 * borrador no se puede crear, la aceptación tampoco queda guardada y el usuario ve el
 * error, en vez de una cotización aceptada sin factura. La empresa sale de
 * {@link CompanyContext} y debe coincidir con la de la cotización.</p>
 */
@Component
public class QuoteAcceptedInvoiceDraftListener {

    private final InvoiceDraftService draftService;

    public QuoteAcceptedInvoiceDraftListener(InvoiceDraftService draftService) {
        this.draftService = draftService;
    }

    @EventListener
    public void onQuoteAccepted(QuoteAcceptedEvent event) {
        Quote quote = event.getQuote();
        CompanyId companyId = CompanyContext.requireCompanyId();
        if (!TenantGuard.belongsTo(quote.getCompanyId(), companyId)) {
            // No debería pasar (acceptQuote ya lo verifica); nunca se crea en otra empresa.
            throw new ResourceNotFoundException("Cotización no encontrada");
        }
        draftService.createFromQuote(companyId, quote.getId(), quote.getClientRut(), quote.getClientName(),
                quote.getLines().stream()
                        .map(l -> new InvoiceDraftService.QuoteLineData(l.getDescription(), l.getQuantity(),
                                l.getUnitPrice(), l.isExempt()))
                        .toList());
    }
}
