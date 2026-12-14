package com.casrusil.siierpai.modules.invoicing.application.service;

import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceProcessingError;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceProcessingErrorRepository;
import com.casrusil.siierpai.shared.domain.exception.ConflictException;
import com.casrusil.siierpai.shared.domain.exception.ResourceNotFoundException;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** B06: el mensaje guardado es apto para el usuario y lleva un código estable. */
class InvoiceProcessingErrorServiceTest {

    private final InvoiceProcessingErrorRepository repository = mock(InvoiceProcessingErrorRepository.class);
    private final Instant now = Instant.parse("2026-12-14T03:00:00Z");
    private final InvoiceProcessingErrorService service = new InvoiceProcessingErrorService(repository,
            Clock.fixed(now, ZoneOffset.UTC));
    private final CompanyId company = new CompanyId(UUID.randomUUID());

    InvoiceProcessingErrorServiceTest() {
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void errorDeValidacion_seMuestraTalCual() {
        InvoiceProcessingError e = service.record(company, InvoiceProcessingError.SOURCE_RCV_SYNC, "Tipo 33 folio 1",
                new IllegalArgumentException("Monto total inválido"));

        assertEquals(InvoiceProcessingErrorService.RCV_DOCUMENT_INVALID, e.errorCode());
        assertEquals("Monto total inválido", e.message());
        assertEquals(company, e.companyId());
        assertEquals(now, e.occurredAt());
        assertFalse(e.isResolved());
    }

    @Test
    void errorDeDominioConCodigo_conservaElCodigo() {
        InvoiceProcessingError e = service.record(company, InvoiceProcessingError.SOURCE_RCV_SYNC, "ref",
                new ConflictException("ALGUN_CODIGO", "No se puede"));

        assertEquals("ALGUN_CODIGO", e.errorCode());
        assertEquals("No se puede", e.message());
    }

    @Test
    void errorInterno_noExponeElDetalle() {
        InvoiceProcessingError e = service.record(company, InvoiceProcessingError.SOURCE_RCV_SYNC, "ref",
                new NullPointerException("campo x de la tabla y"));

        assertEquals(InvoiceProcessingErrorService.RCV_DOCUMENT_INTERNAL_ERROR, e.errorCode());
        assertFalse(e.message().contains("tabla"), e.message());
        assertTrue(e.message().startsWith("Error interno al registrar el documento (ref "), e.message());
    }

    @Test
    void resolverUnErrorAjeno_es404() {
        UUID id = UUID.randomUUID();
        when(repository.resolve(company, id, now)).thenReturn(false);

        assertThrows(ResourceNotFoundException.class, () -> service.resolve(company, id));
    }
}
