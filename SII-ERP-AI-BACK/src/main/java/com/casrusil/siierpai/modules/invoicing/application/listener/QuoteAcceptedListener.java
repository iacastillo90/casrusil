package com.casrusil.siierpai.modules.invoicing.application.listener;

import com.casrusil.siierpai.modules.crm.domain.event.QuoteAcceptedEvent;
import com.casrusil.siierpai.modules.crm.domain.model.Quote;
import com.casrusil.siierpai.modules.invoicing.application.service.InvoiceDraftService;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceDraft;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Al aceptar una cotización se prepara un borrador de factura para revisar. Nunca se emite
 * automáticamente: la emisión (folio, firma y envío al SII) queda para una revisión final.
 *
 * <p>Los precios de la cotización se toman como netos; el borrador suma el IVA del 19 %.</p>
 */
@Component
public class QuoteAcceptedListener {

    private static final Logger logger = LoggerFactory.getLogger(QuoteAcceptedListener.class);

    private final InvoiceDraftService invoiceDraftService;

    public QuoteAcceptedListener(InvoiceDraftService invoiceDraftService) {
        this.invoiceDraftService = invoiceDraftService;
    }

    @EventListener
    public void onQuoteAccepted(QuoteAcceptedEvent event) {
        Quote quote = event.getQuote();
        List<InvoiceDraft.Line> lines;
        try {
            lines = quote.getLines() == null ? List.of()
                    : quote.getLines().stream()
                            .map(l -> new InvoiceDraft.Line(l.getDescription(), l.getQuantity(), l.getUnitPrice()))
                            .toList();
        } catch (IllegalArgumentException e) {
            lines = List.of();
        }
        if (lines.isEmpty()) {
            // La aceptación de la cotización no se revierte: el borrador se puede preparar a mano.
            logger.warn("La cotización {} no tiene líneas válidas; no se preparó borrador de factura.", quote.getId());
            return;
        }
        InvoiceDraft draft = invoiceDraftService.createFromSource(quote.getCompanyId(), InvoiceDraft.SOURCE_QUOTE,
                quote.getId(), quote.getClientRut(), quote.getClientName(), lines);
        if (draft != null) {
            logger.info("Borrador de factura {} creado desde la cotización {}", draft.getId(), quote.getId());
        }
    }
}
