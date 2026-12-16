package com.casrusil.siierpai.modules.invoicing.infrastructure.adapter.in.rest;

import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.CreateInvoiceUseCase;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import com.casrusil.siierpai.modules.fees.application.service.FeeReceiptService;
import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.partners.domain.port.out.PartnerRepository;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class InvoiceImportControllerTest {

    private MockMvc mockMvc;
    private StubCreateInvoiceUseCase createInvoiceUseCase;
    private com.casrusil.siierpai.modules.accounting.domain.port.out.AccountRepository accountRepository;
    private PartnerRepository partnerRepository;
    private CompanyRepository companyRepository;
    private final CompanyId companyId = new CompanyId(UUID.randomUUID());

    @BeforeEach
    void setUp() {
        createInvoiceUseCase = new StubCreateInvoiceUseCase();
        accountRepository = org.mockito.Mockito.mock(com.casrusil.siierpai.modules.accounting.domain.port.out.AccountRepository.class);
        partnerRepository = org.mockito.Mockito.mock(PartnerRepository.class);
        companyRepository = org.mockito.Mockito.mock(CompanyRepository.class);
        Company company = Company.create("76123456-0", "Empresa Propia SpA", "contacto@empresa.cl");
        org.mockito.Mockito.when(companyRepository.findById(companyId)).thenReturn(java.util.Optional.of(company));

        InvoiceImportController controller = new InvoiceImportController(createInvoiceUseCase, accountRepository,
                partnerRepository, companyRepository);
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void importSiiCsv_shouldParseAndCreateInvoices() throws Exception {
        // Formato real del Registro de Ventas del SII: ';' como separador y fechas dd/MM/yyyy.
        String csvContent = "Nro;Tipo Doc;Tipo Venta;Rut cliente;Razon Social;Folio;Fecha Docto;Monto Exento;Monto Neto;Monto IVA;Monto total\n"
                + "1;33;Del Giro;12345678-5;Cliente Uno SpA;1001;27/10/2023;0;100000;19000;119000";
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "invoices.csv",
                MediaType.TEXT_PLAIN_VALUE,
                csvContent.getBytes());

        // La empresa viene del JWT (CompanyContext); el cliente ya no envía companyId.
        ScopedValue.where(CompanyContext.COMPANY_ID, companyId).call(() -> mockMvc
                .perform(multipart("/api/v1/invoices/import/sii-csv")
                        .file(file)
                        .param("bookType", "SALE"))
                .andExpect(status().isOk()));

        assertEquals(1, createInvoiceUseCase.createdInvoices.size());
        Invoice created = createInvoiceUseCase.createdInvoices.get(0);
        assertEquals(Invoice.ORIGIN_MANUAL, created.getOrigin());
        assertEquals(companyId, created.getCompanyId());
        // En una venta, el emisor es la propia empresa (RUT real, no un marcador).
        assertEquals("76123456-0", created.getIssuerRut());
    }

    static class StubCreateInvoiceUseCase implements CreateInvoiceUseCase {
        List<Invoice> createdInvoices = new ArrayList<>();

        @Override
        public Invoice createInvoice(Invoice invoice) {
            createdInvoices.add(invoice);
            return invoice;
        }
    }
}