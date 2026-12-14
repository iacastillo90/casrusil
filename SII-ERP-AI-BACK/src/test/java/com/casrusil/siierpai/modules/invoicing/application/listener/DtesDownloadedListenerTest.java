package com.casrusil.siierpai.modules.invoicing.application.listener;

import com.casrusil.siierpai.modules.integration_sii.domain.event.DtesDownloadedEvent;
import com.casrusil.siierpai.modules.integration_sii.domain.model.RcvBookType;
import com.casrusil.siierpai.modules.integration_sii.domain.model.RcvData;
import com.casrusil.siierpai.modules.invoicing.application.service.InvoiceProcessingErrorService;
import com.casrusil.siierpai.modules.invoicing.domain.exception.InvoiceAlreadyExistsException;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceProcessingError;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.CreateInvoiceUseCase;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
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

        listener.handle(new DtesDownloadedEvent(company, RcvBookType.COMPRA, List.of(ok, broken, existing)));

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

        listener.handle(new DtesDownloadedEvent(company, RcvBookType.COMPRA, List.of(rcv(7))));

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

        listener.handle(new DtesDownloadedEvent(company, RcvBookType.COMPRA, List.of(rcv(8))));

        verifyNoInteractions(createInvoice);
        verify(errors).record(eq(company), eq(InvoiceProcessingError.SOURCE_RCV_SYNC), eq("Tipo 33 folio 8 de 76123456-7"),
                argThat(e -> e instanceof IllegalArgumentException && e.getMessage().contains("no tiene RUT")));
    }

    // ---------------- D9: el libro del RCV decide si es compra o venta ----------------

    @Test
    void elLibroDeComprasRegistraUnaCompraDelProveedor() {
        when(createInvoice.createInvoice(any())).thenAnswer(inv -> inv.getArgument(0));

        listener.handle(new DtesDownloadedEvent(company, RcvBookType.COMPRA, List.of(rcv(21))));

        Invoice invoice = captured();
        assertEquals(TransactionType.PURCHASE, invoice.getTransactionType());
        assertEquals("76123456-7", invoice.getIssuerRut());
        assertEquals("77777777-7", invoice.getReceiverRut());
        assertEquals("Proveedor SpA", invoice.getBusinessName());
        assertNull(invoice.getReceiverName());
        assertEquals(Invoice.ORIGIN_SII, invoice.getOrigin());
    }

    @Test
    void elLibroDeVentasRegistraUnaVentaDeLaEmpresaAlCliente() {
        when(createInvoice.createInvoice(any())).thenAnswer(inv -> inv.getArgument(0));

        listener.handle(new DtesDownloadedEvent(company, RcvBookType.VENTA, List.of(sale(31))));

        Invoice invoice = captured();
        assertEquals(TransactionType.SALE, invoice.getTransactionType());
        assertEquals("77777777-7", invoice.getIssuerRut());
        assertEquals("96555444-3", invoice.getReceiverRut());
        assertEquals("Cliente Ltda", invoice.getReceiverName());
        assertEquals(Invoice.ORIGIN_SII, invoice.getOrigin());
        assertEquals(0, new BigDecimal("19000").compareTo(invoice.getTaxAmount()));
        verify(errors).resolveByReference(company, InvoiceProcessingError.SOURCE_RCV_SYNC,
                "Venta tipo 33 folio 31 a 96555444-3");
    }

    @Test
    void unaVentaSinRutDelCliente_quedaComoErrorYNoComoCompra() {
        // La fila trae el RUT de la propia empresa (con otro formato): no hay cliente.
        RcvData sinCliente = new RcvData(33, 32L, "77.777.777-7", "Mi Empresa", LocalDate.of(2026, 11, 5),
                new BigDecimal("119000"), new BigDecimal("100000"), new BigDecimal("19000"), "REGISTRO");

        listener.handle(new DtesDownloadedEvent(company, RcvBookType.VENTA, List.of(sinCliente)));

        verifyNoInteractions(createInvoice);
        verify(errors).record(eq(company), eq(InvoiceProcessingError.SOURCE_RCV_SYNC),
                eq("Venta tipo 33 folio 32 a 77.777.777-7"),
                argThat(e -> e.getMessage().contains("no trae el RUT del cliente")));
    }

    @Test
    void unaVentaYaEmitidaDesdeElSistemaNoSeDuplica() {
        // Misma empresa, tipo, folio y emisor que la emisión propia: la clave única la detecta.
        when(createInvoice.createInvoice(any())).thenThrow(new InvoiceAlreadyExistsException("ya existe"));

        listener.handle(new DtesDownloadedEvent(company, RcvBookType.VENTA, List.of(sale(33))));

        verify(errors, never()).record(any(), any(), any(), any());
        verify(errors).resolveByReference(company, InvoiceProcessingError.SOURCE_RCV_SYNC,
                "Venta tipo 33 folio 33 a 96555444-3");
    }

    @Test
    void elEventoSinLibroNoSePuedeCrear() {
        assertThrows(NullPointerException.class,
                () -> new DtesDownloadedEvent(company, null, List.of(rcv(1))));
    }

    private Invoice captured() {
        ArgumentCaptor<Invoice> invoice = ArgumentCaptor.forClass(Invoice.class);
        verify(createInvoice).createInvoice(invoice.capture());
        return invoice.getValue();
    }

    private static RcvData sale(long folio) {
        return new RcvData(33, folio, "96555444-3", "Cliente Ltda", LocalDate.of(2026, 11, 7),
                new BigDecimal("119000"), new BigDecimal("100000"), new BigDecimal("19000"), "REGISTRO");
    }

    private static RcvData rcv(long folio) {
        return new RcvData(33, folio, "76123456-7", "Proveedor SpA", LocalDate.of(2026, 11, 5),
                new BigDecimal("119000"), new BigDecimal("100000"), new BigDecimal("19000"), "REGISTRO");
    }
}
