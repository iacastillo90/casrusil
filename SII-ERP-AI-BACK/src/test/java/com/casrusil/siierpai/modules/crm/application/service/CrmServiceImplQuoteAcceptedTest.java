package com.casrusil.siierpai.modules.crm.application.service;

import com.casrusil.siierpai.modules.crm.domain.event.QuoteAcceptedEvent;
import com.casrusil.siierpai.modules.crm.domain.model.Quote;
import com.casrusil.siierpai.modules.crm.domain.model.QuoteLine;
import com.casrusil.siierpai.modules.crm.domain.port.out.LeadRepository;
import com.casrusil.siierpai.modules.crm.domain.port.out.QuoteRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** D11: aceptar una cotización publica {@link QuoteAcceptedEvent} una sola vez. */
class CrmServiceImplQuoteAcceptedTest {

    private final LeadRepository leads = mock(LeadRepository.class);
    private final QuoteRepository quotes = mock(QuoteRepository.class);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private final CrmServiceImpl service = new CrmServiceImpl(leads, quotes, publisher);

    @Test
    void aceptarPublicaElEventoConLaCotizacionGuardada() {
        CompanyId company = CompanyId.random();
        Quote quote = quote(company, "DRAFT");
        when(quotes.findById(quote.getId())).thenReturn(Optional.of(quote));
        when(quotes.save(any())).thenAnswer(inv -> inv.getArgument(0));

        CompanyContext.runInCompanyContext(company, () -> service.acceptQuote(quote.getId()));

        ArgumentCaptor<QuoteAcceptedEvent> event = ArgumentCaptor.forClass(QuoteAcceptedEvent.class);
        verify(publisher).publishEvent(event.capture());
        QuoteAcceptedEvent accepted = event.getValue();
        assertSame(quote, accepted.getQuote());
        assertEquals("ACCEPTED", accepted.getQuote().getStatus());
    }

    @Test
    void aceptarDosVecesNoRepiteElEvento() {
        CompanyId company = CompanyId.random();
        Quote quote = quote(company, "ACCEPTED");
        when(quotes.findById(quote.getId())).thenReturn(Optional.of(quote));

        CompanyContext.runInCompanyContext(company, () -> service.acceptQuote(quote.getId()));

        verifyNoInteractions(publisher);
        verify(quotes, never()).save(any());
    }

    private static Quote quote(CompanyId company, String status) {
        return new Quote(UUID.randomUUID(), company, null, "76.123.456-7", "Cliente", LocalDate.now(),
                LocalDate.now().plusDays(10), status,
                List.of(new QuoteLine(UUID.randomUUID(), "Servicio", BigDecimal.ONE, new BigDecimal("100000"))));
    }
}
