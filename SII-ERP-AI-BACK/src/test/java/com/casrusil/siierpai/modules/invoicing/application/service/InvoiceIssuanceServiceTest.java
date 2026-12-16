package com.casrusil.siierpai.modules.invoicing.application.service;

import com.casrusil.siierpai.modules.integration_sii.domain.port.out.CafRepository;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceLine;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.CreateInvoiceUseCase;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository;
import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class InvoiceIssuanceServiceTest {

    private final CompanyId companyId = new CompanyId(UUID.randomUUID());
    private CreateInvoiceUseCase createInvoiceUseCase;
    private InvoiceDraftService draftService;
    private CafRepository cafRepository;
    private InvoiceRepository invoiceRepository;
    private CompanyRepository companyRepository;
    private InvoiceIssuanceService service;

    @BeforeEach
    void setUp() {
        createInvoiceUseCase = mock(CreateInvoiceUseCase.class);
        draftService = mock(InvoiceDraftService.class);
        cafRepository = mock(CafRepository.class);
        invoiceRepository = mock(InvoiceRepository.class);
        companyRepository = mock(CompanyRepository.class);
        when(createInvoiceUseCase.createInvoice(any(Invoice.class))).thenAnswer(i -> i.getArgument(0));
        when(companyRepository.findById(companyId)).thenReturn(Optional.of(
                Company.create("76.123.456-K", "Emisora SpA", "contacto@emisora.cl")));
        service = new InvoiceIssuanceService(createInvoiceUseCase, draftService, cafRepository, invoiceRepository,
                companyRepository);
    }

    private InvoiceIssuanceService.IssueCommand command(Long folio, UUID draftId) {
        return new InvoiceIssuanceService.IssueCommand(InvoiceType.FACTURA_ELECTRONICA, folio, null, null,
                "76.086.428-5", "Cliente SpA", LocalDate.of(2026, 12, 15), new BigDecimal("100000"),
                new BigDecimal("19000"), new BigDecimal("119000"),
                List.of(new InvoiceLine(1, "Mantención", null, BigDecimal.ONE, new BigDecimal("100000"),
                        new BigDecimal("100000"), "UN")),
                draftId);
    }

    @Test
    void sinFolioTomaElSiguienteDelCafYElEmisorDeLaEmpresa() {
        when(invoiceRepository.findMaxFolioByCompanyIdAndTypeCode(companyId, 33)).thenReturn(40L);
        when(cafRepository.allocateNextFolio(companyId, "33", 41L)).thenReturn(Optional.of(41L));

        Invoice invoice = service.issue(companyId, command(null, null));

        assertThat(invoice.getFolio()).isEqualTo(41L);
        assertThat(invoice.getIssuerRut()).isEqualTo("76123456-K");
        assertThat(invoice.getReceiverRut()).isEqualTo("76086428-5");
        verifyNoInteractions(draftService);
    }

    @Test
    void sinCafDisponibleNoEmiteNada() {
        when(cafRepository.allocateNextFolio(any(), any(), anyLong())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.issue(companyId, command(null, null)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("CAF tipo 33");
        verifyNoInteractions(createInvoiceUseCase);
    }

    @Test
    void desdeUnBorradorLoMarcaEmitidoConLaFactura() {
        UUID draftId = UUID.randomUUID();

        Invoice invoice = service.issue(companyId, command(7L, draftId));

        verify(draftService).requireIssuable(companyId, draftId);
        verify(draftService).markIssued(companyId, draftId, invoice.getId());
        verifyNoInteractions(cafRepository);
    }

    @Test
    void unBorradorYaEmitidoNoSeVuelveAEmitir() {
        UUID draftId = UUID.randomUUID();
        when(draftService.requireIssuable(companyId, draftId)).thenThrow(new IllegalStateException("ya emitido"));

        assertThatThrownBy(() -> service.issue(companyId, command(7L, draftId)))
                .isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(createInvoiceUseCase);
    }
}
