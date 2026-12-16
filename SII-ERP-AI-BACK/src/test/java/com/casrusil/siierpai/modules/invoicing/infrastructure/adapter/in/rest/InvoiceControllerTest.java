package com.casrusil.siierpai.modules.invoicing.infrastructure.adapter.in.rest;

import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.CreateInvoiceUseCase;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.SearchInvoicesUseCase;
import com.casrusil.siierpai.modules.invoicing.domain.service.InvoiceDispatchService;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.web.GlobalExceptionHandler;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Test del controlador sin levantar Spring: la empresa sale del CompanyContext
 * (lo fija el filtro de seguridad a partir del JWT), nunca del request.
 */
class InvoiceControllerTest {

    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules()
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    private final CompanyId companyId = new CompanyId(UUID.randomUUID());

    private CreateInvoiceUseCase createInvoiceUseCase;
    private SearchInvoicesUseCase searchInvoicesUseCase;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        createInvoiceUseCase = mock(CreateInvoiceUseCase.class);
        searchInvoicesUseCase = mock(SearchInvoicesUseCase.class);
        InvoiceController controller = new InvoiceController(createInvoiceUseCase, searchInvoicesUseCase,
                mock(InvoiceDispatchService.class),
                new com.casrusil.siierpai.modules.invoicing.application.service.InvoiceIssuanceService(
                        createInvoiceUseCase,
                        mock(com.casrusil.siierpai.modules.invoicing.application.service.InvoiceDraftService.class),
                        mock(com.casrusil.siierpai.modules.integration_sii.domain.port.out.CafRepository.class),
                        mock(com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository.class),
                        mock(com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository.class)),
                mock(com.casrusil.siierpai.modules.invoicing.domain.port.in.ManageInvoiceUseCase.class));
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .build();
    }

    private InvoiceController.CreateInvoiceRequest request(String total, String net, String tax) {
        return new InvoiceController.CreateInvoiceRequest(33, 123L, "76123456-7", "76987654-3", "Emisor SpA", null,
                LocalDate.of(2025, 10, 5), new BigDecimal(total), new BigDecimal(net), new BigDecimal(tax),
                List.of(new InvoiceController.InvoiceLineRequest("Item 1", BigDecimal.ONE, new BigDecimal(net),
                        new BigDecimal(net))), null);
    }

    private void inCompany(ThrowingRunnable r) {
        ScopedValue.where(CompanyContext.COMPANY_ID, companyId).run(() -> {
            try {
                r.run();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    interface ThrowingRunnable {
        void run() throws Exception;
    }

    @Test
    void createInvoiceUsaLaEmpresaDelContexto() {
        when(createInvoiceUseCase.createInvoice(any(Invoice.class))).thenAnswer(inv -> inv.getArgument(0));

        inCompany(() -> mockMvc.perform(post("/api/v1/invoices")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request("1190", "1000", "190"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.folio").value(123)));

        ArgumentCaptor<Invoice> captor = ArgumentCaptor.forClass(Invoice.class);
        verify(createInvoiceUseCase).createInvoice(captor.capture());
        assertEquals(companyId, captor.getValue().getCompanyId());
        assertEquals(InvoiceType.FACTURA_ELECTRONICA, captor.getValue().getType());
    }

    @Test
    void createInvoiceRechazaRequestInvalido() {
        InvoiceController.CreateInvoiceRequest sinFolio = new InvoiceController.CreateInvoiceRequest(33, null,
                "76123456-7", "76987654-3", "Emisor SpA", null, LocalDate.of(2025, 10, 5), new BigDecimal("1190"),
                new BigDecimal("1000"), new BigDecimal("190"), Collections.emptyList(), null);

        inCompany(() -> mockMvc.perform(post("/api/v1/invoices")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(sinFolio)))
                .andExpect(status().isBadRequest()));

        verifyNoInteractions(createInvoiceUseCase);
    }

    @Test
    void getInvoicesDevuelveSoloLasDeLaEmpresa() {
        Invoice invoice = Invoice.create(companyId, InvoiceType.FACTURA_ELECTRONICA, 123L, "76123456-7",
                "76987654-3", LocalDate.of(2025, 10, 5), new BigDecimal("1000"), new BigDecimal("190"),
                new BigDecimal("1190"), Collections.emptyList());
        when(searchInvoicesUseCase.getInvoicesByCompany(companyId)).thenReturn(List.of(invoice));

        inCompany(() -> mockMvc.perform(get("/api/v1/invoices"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].folio").value(123)));
    }
}
