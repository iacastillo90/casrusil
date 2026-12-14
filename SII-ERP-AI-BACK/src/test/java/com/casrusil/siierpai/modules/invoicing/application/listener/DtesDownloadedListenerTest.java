package com.casrusil.siierpai.modules.invoicing.application.listener;

import com.casrusil.siierpai.modules.integration_sii.domain.event.DtesDownloadedEvent;
import com.casrusil.siierpai.modules.integration_sii.domain.model.RcvData;
import com.casrusil.siierpai.modules.invoicing.application.service.InvoiceProcessingErrorService;
import com.casrusil.siierpai.modules.invoicing.domain.exception.InvoiceAlreadyExistsException;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceProcessingError;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.CreateInvoiceUseCase;
import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * B06: un folio del RCV que no se puede registrar ya no queda solo en el log: se guarda
 * como error de la empresa. Un folio que ya existía no es un error, y uno que se
 * registra resuelve su error anterior.
 */
class DtesDownloadedListenerTest {

    private final CreateInvoiceUseCase createInvoice = mock(CreateInvoiceUseCase.class);
    private final InvoiceProcessingErrorService errors = mock(InvoiceProcessingErrorService.class);
    private final CompanyRepository companies = mock(CompanyRepository.class);
    private final DtesDownloadedListener listener = new DtesDownloadedListener(createInvoice, errors, companies);
    private final CompanyId company = new CompanyId(UUID.randomUUID());

    DtesDownloadedListenerTest() {
        Company own = mock(Company.class);
        when(own.getRut()).thenReturn("77777777-7");
        when(companies.findById(company)).thenReturn(Optional.of(own));
    }

    @Test
    void cadaFolioFallidoQuedaRegistrado_yLosDemasSiguen() {
        RcvData ok = rcv(101);
        RcvData broken = rcv(102);
        RcvData existing = rcv(103);
        RuntimeException failure = new IllegalArgumentException("Monto total inválido");
        when(createInvoice.createInvoice(any())).thenAnswer(inv -> {
            Invoice invoice = inv.getArgument(0);
            if (invoice.getFolio() == 102L) throw failure;
            if (invoice.getFolio() == 103L) throw new InvoiceAlreadyExistsException("ya existe");
            return invoice;
        });

        listener.handle(new DtesDownloadedEvent(company, List.of(ok, broken, existing)));

        verify(createInvoice, times(3)).createInvoice(any());
        ArgumentCaptor<Exception> cause = ArgumentCaptor.forClass(Exception.class);
        verify(errors).record(eq(company), eq(InvoiceProcessingError.SOURCE_RCV_SYNC),
                eq("Tipo 33 folio 102 de 76123456-7"), cause.capture());
        assertSame(failure, cause.getValue());
        verify(errors, times(1)).record(any(), any(), any(), any());
        // El nuevo y el que ya existía cierran sus errores anteriores, si los hubiera.
        verify(errors).resolveByReference(company, InvoiceProcessingError.SOURCE_RCV_SYNC,
                "Tipo 33 folio 101 de 76123456-7");
        verify(errors).resolveByReference(company, InvoiceProcessingError.SOURCE_RCV_SYNC,
                "Tipo 33 folio 103 de 76123456-7");
        verify(errors, never()).resolveByReference(any(), any(), argThat(r -> r.contains("folio 102")));
    }

    @Test
    void laFacturaSeCreaEnLaEmpresaDelEvento() {
        when(createInvoice.createInvoice(any())).thenAnswer(inv -> inv.getArgument(0));

        listener.handle(new DtesDownloadedEvent(company, List.of(rcv(7))));

        ArgumentCaptor<Invoice> invoice = ArgumentCaptor.forClass(Invoice.class);
        verify(createInvoice).createInvoice(invoice.capture());
        assertEquals(company, invoice.getValue().getCompanyId());
        // Antes el receptor quedaba nulo y la base rechazaba el folio en silencio.
        assertEquals("77777777-7", invoice.getValue().getReceiverRut());
        verifyNoMoreInteractions(createInvoice);
    }

    @Test
    void sinRutDeLaEmpresa_cadaFolioQuedaComoErrorConElMotivo() {
        when(companies.findById(company)).thenReturn(Optional.empty());

        listener.handle(new DtesDownloadedEvent(company, List.of(rcv(8))));

        verifyNoInteractions(createInvoice);
        verify(errors).record(eq(company), eq(InvoiceProcessingError.SOURCE_RCV_SYNC), eq("Tipo 33 folio 8 de 76123456-7"),
                argThat(e -> e instanceof IllegalArgumentException && e.getMessage().contains("no tiene RUT")));
    }

    private static RcvData rcv(long folio) {
        return new RcvData(33, folio, "76123456-7", "Proveedor SpA", LocalDate.of(2026, 11, 5),
                new BigDecimal("119000"), new BigDecimal("100000"), new BigDecimal("19000"), "REGISTRO");
    }
}
