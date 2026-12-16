package com.casrusil.siierpai.modules.crm.application.service;

import com.casrusil.siierpai.modules.crm.domain.model.Lead;
import com.casrusil.siierpai.modules.crm.domain.model.LeadStatus;
import com.casrusil.siierpai.modules.crm.domain.model.Quote;
import com.casrusil.siierpai.modules.crm.domain.model.QuoteLine;
import com.casrusil.siierpai.modules.crm.domain.port.in.CrmUseCase;
import com.casrusil.siierpai.modules.crm.domain.port.out.LeadRepository;
import com.casrusil.siierpai.modules.crm.domain.port.out.QuoteRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Service
public class CrmServiceImpl implements CrmUseCase {

    private final LeadRepository leadRepository;
    private final QuoteRepository quoteRepository;
    private final org.springframework.context.ApplicationEventPublisher eventPublisher;

    public CrmServiceImpl(LeadRepository leadRepository, QuoteRepository quoteRepository,
            org.springframework.context.ApplicationEventPublisher eventPublisher) {
        this.leadRepository = leadRepository;
        this.quoteRepository = quoteRepository;
        this.eventPublisher = eventPublisher;
    }

    @Override
    @Transactional
    public Lead createLead(CompanyId companyId, String contactName, String companyName, String email, String phone) {
        Lead lead = Lead.create(companyId, contactName, companyName, email, phone);
        return leadRepository.save(lead);
    }

    @Override
    @Transactional
    public Lead updateLeadStatus(UUID leadId, LeadStatus status) {
        Lead lead = com.casrusil.siierpai.shared.infrastructure.context.TenantGuard.requireOwned(leadRepository.findById(leadId), Lead::getCompanyId, "Lead");
        lead.updateStatus(status);
        return leadRepository.save(lead);
    }

    @Override
    public List<Lead> getLeadsByCompany(CompanyId companyId) {
        return leadRepository.findByCompanyId(companyId);
    }

    @Override
    @Transactional
    public Quote createQuote(CompanyId companyId, UUID leadId, String clientRut, String clientName, LocalDate expirationDate, List<QuoteLine> lines) {
        Quote quote = Quote.create(companyId, leadId, clientRut, clientName, expirationDate, lines);
        return quoteRepository.save(quote);
    }

    @Override
    @Transactional
    public Quote acceptQuote(UUID quoteId) {
        Quote quote = com.casrusil.siierpai.shared.infrastructure.context.TenantGuard.requireOwned(quoteRepository.findById(quoteId), Quote::getCompanyId, "Cotización");
        quote.markAsAccepted();
        Quote saved = quoteRepository.save(quote);

        // El negocio queda ganado en el embudo.
        if (quote.getLeadId() != null) {
            leadRepository.findById(quote.getLeadId())
                    .filter(lead -> lead.getCompanyId().equals(quote.getCompanyId()))
                    .ifPresent(lead -> {
                        lead.updateStatus(LeadStatus.WON);
                        leadRepository.save(lead);
                    });
        }
        // La factura NO se crea sola: una factura electrónica necesita folio del CAF, firma y envío al
        // SII, y contabilizarla antes de emitirla adelantaría la venta. Se publica el evento para que
        // facturación la ofrezca como borrador a partir de la cotización.
        eventPublisher.publishEvent(new com.casrusil.siierpai.modules.crm.domain.event.QuoteAcceptedEvent(this, saved));
        return saved;
    }

    @Override
    @Transactional
    public Quote rejectQuote(UUID quoteId) {
        Quote quote = com.casrusil.siierpai.shared.infrastructure.context.TenantGuard.requireOwned(quoteRepository.findById(quoteId), Quote::getCompanyId, "Cotización");
        quote.markAsRejected();
        return quoteRepository.save(quote);
    }

    @Override
    public List<Quote> getQuotesByCompany(CompanyId companyId) {
        return quoteRepository.findByCompanyId(companyId);
    }
}
