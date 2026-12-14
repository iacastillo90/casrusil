package com.casrusil.siierpai.modules.accounting.integration;

import com.casrusil.siierpai.modules.accounting.application.service.PartnerLedgerService;
import com.casrusil.siierpai.modules.accounting.domain.dto.PartnerSummaryDTO;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.model.PartnerType;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.accounting.domain.service.PeriodClosingService;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.model.PaymentStatus;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.CreateInvoiceUseCase;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository;
import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.sso.domain.model.User;
import com.casrusil.siierpai.modules.sso.domain.model.UserRole;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import com.casrusil.siierpai.modules.sso.domain.port.out.UserRepository;
import com.casrusil.siierpai.modules.sso.infrastructure.security.JwtTokenProvider;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.domain.valueobject.UserId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import com.casrusil.siierpai.shared.test.BaseIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Registro de pagos: POST /accounting/ledger/partners/payments. Pago parcial, pago
 * total (la factura queda PAID), sobrepago (422), factura de otra empresa (404),
 * período cerrado (422) y pago de una compra (D Proveedores / H Banco).
 */
@AutoConfigureMockMvc
@Transactional
class RegistroPagosIntegrationTest extends BaseIntegrationTest {

    private static final String CLIENTE = "78333333-3";
    private static final String PROVEEDOR = "79444444-7";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @Autowired private CompanyRepository companyRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private CreateInvoiceUseCase createInvoiceUseCase;
    @Autowired private InvoiceRepository invoiceRepository;
    @Autowired private AccountingEntryRepository entryRepository;
    @Autowired private PartnerLedgerService partnerLedgerService;
    @Autowired private PeriodClosingService periodClosingService;

    private CompanyId company;
    private String ownRut;
    private String token;
    private final LocalDate today = LocalDate.now();

    @BeforeEach
    void seed() {
        String stamp = UUID.randomUUID().toString().substring(0, 8);
        ownRut = "76444444-" + stamp.charAt(0);
        company = companyRepository.save(Company.create(ownRut, "Pagos " + stamp, "pagos-" + stamp + "@example.com"))
                .getId();
        User admin = userRepository.save(User.create("pagos-" + stamp + "@example.com", "Admin", "x", UserRole.ADMIN,
                company));
        token = jwtTokenProvider.generateToken(admin.getId(), company, UserRole.ADMIN);
    }

    @Test
    void pagoParcialYLuegoTotal_dejaLaFacturaPagada() throws Exception {
        Invoice sale = sale(company, 501, today, 100_000, 19_000, 119_000);

        JsonNode partial = pay(sale.getId(), today, 50_000, "BANCO", status().isCreated());
        assertThat(partial.get("saldoAnterior").decimalValue()).isEqualByComparingTo("119000");
        assertThat(partial.get("saldoPendiente").decimalValue()).isEqualByComparingTo("69000");
        assertThat(partial.get("estadoFactura").asText()).isEqualTo("PENDING");
        assertThat(customer().totalDebt()).isEqualByComparingTo("69000");
        assertThat(invoiceRepository.findById(sale.getId()).orElseThrow().getStatus()).isEqualTo(PaymentStatus.PENDING);

        // Asiento: D Banco / H Clientes con el RUT del cliente.
        AccountingEntry entry = entryRepository.findById(company, UUID.fromString(partial.get("entryId").asText()))
                .orElseThrow();
        assertThat(entry.getTaxPayerId()).isEqualTo(CLIENTE);
        assertThat(entry.getLines()).extracting(AccountingEntryLine::accountCode).containsExactly("110201", "110501");

        JsonNode total = pay(sale.getId(), today, 69_000, "CAJA", status().isCreated());
        assertThat(total.get("saldoPendiente").decimalValue()).isEqualByComparingTo("0");
        assertThat(total.get("estadoFactura").asText()).isEqualTo("PAID");
        assertThat(invoiceRepository.findById(sale.getId()).orElseThrow().getStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(partnerLedgerService.getSummaries(company, PartnerType.CUSTOMER)).isEmpty();
    }

    @Test
    void sobrepago_422YNoRegistraNada() throws Exception {
        Invoice sale = sale(company, 502, today, 100_000, 19_000, 119_000);
        pay(sale.getId(), today, 100_000, "BANCO", status().isCreated());

        JsonNode error = pay(sale.getId(), today, 19_001, "BANCO", status().isUnprocessableEntity());
        // B32: código estable y montos en CLP.
        assertThat(error.get("errorCode").asText()).isEqualTo("PAYMENT_EXCEEDS_BALANCE");
        assertThat(error.get("message").asText())
                .isEqualTo("El monto $19.001 supera el saldo pendiente de la factura ($19.000).");

        assertThat(customer().totalDebt()).isEqualByComparingTo("19000");
        assertThat(entryRepository.findByReference(company, "PAYMENT", sale.getId().toString())).hasSize(1);
    }

    @Test
    void facturaDeOtraEmpresa_404() throws Exception {
        String stamp = UUID.randomUUID().toString().substring(0, 8);
        CompanyId other = companyRepository.save(Company.create("76555555-" + stamp.charAt(0), "Otra " + stamp,
                "otra-" + stamp + "@example.com")).getId();
        Invoice foreign = sale(other, 503, today, 10_000, 1_900, 11_900);

        pay(foreign.getId(), today, 1_000, "BANCO", status().isNotFound());
        assertThat(entryRepository.findByReference(other, "PAYMENT", foreign.getId().toString())).isEmpty();
    }

    @Test
    void periodoCerrado_422() throws Exception {
        YearMonth past = YearMonth.from(today).minusMonths(2);
        Invoice sale = sale(company, 504, past.atDay(10), 10_000, 1_900, 11_900);
        periodClosingService.closePeriod(company, past, UserId.random());

        JsonNode error = pay(sale.getId(), past.atDay(20), 1_000, "BANCO", status().isUnprocessableEntity());
        assertThat(error.get("errorCode").asText()).isEqualTo("PAYMENT_PERIOD_CLOSED");
        // En un período abierto, el mismo pago sí se registra.
        pay(sale.getId(), today, 1_000, "BANCO", status().isCreated());
    }

    @Test
    void validaciones_montoYCuenta_422() throws Exception {
        Invoice sale = sale(company, 505, today, 10_000, 1_900, 11_900);
        pay(sale.getId(), today, 0, "BANCO", status().isUnprocessableEntity());
        pay(sale.getId(), today, 1_000, "TARJETA", status().isUnprocessableEntity());
    }

    @Test
    void pagoDeCompra_debitaProveedores() throws Exception {
        Invoice purchase = inCompany(company, () -> createInvoiceUseCase.createInvoice(
                Invoice.create(company, InvoiceType.FACTURA_ELECTRONICA, 9100L, PROVEEDOR, ownRut, "Proveedor Sur SA",
                        today, new BigDecimal("50000"), new BigDecimal("9500"), new BigDecimal("59500"),
                        BigDecimal.ZERO, BigDecimal.ZERO, Invoice.ORIGIN_SII, TransactionType.PURCHASE,
                        Collections.emptyList())));

        JsonNode r = pay(purchase.getId(), today, 59_500, "BANCO", status().isCreated());

        AccountingEntry entry = entryRepository.findById(company, UUID.fromString(r.get("entryId").asText()))
                .orElseThrow();
        assertThat(entry.getTaxPayerId()).isEqualTo(PROVEEDOR);
        assertThat(entry.getLines()).extracting(AccountingEntryLine::accountCode).containsExactly("210101", "110201");
        assertThat(partnerLedgerService.getSummaries(company, PartnerType.SUPPLIER)).isEmpty();
    }

    // ------------------------------------------------------------------

    private static <T> T inCompany(CompanyId owner, java.util.concurrent.Callable<T> call) {
        try {
            return ScopedValue.where(CompanyContext.COMPANY_ID, owner).call(call);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private PartnerSummaryDTO customer() {
        List<PartnerSummaryDTO> list = partnerLedgerService.getSummaries(company, PartnerType.CUSTOMER);
        assertThat(list).hasSize(1);
        return list.get(0);
    }

    private Invoice sale(CompanyId owner, long folio, LocalDate date, long net, long tax, long total) {
        return inCompany(owner, () -> createInvoiceUseCase.createInvoice(Invoice.create(owner,
                InvoiceType.FACTURA_ELECTRONICA, folio, ownRut, CLIENTE, "Cliente Uno Ltda", date,
                BigDecimal.valueOf(net), BigDecimal.valueOf(tax), BigDecimal.valueOf(total), BigDecimal.ZERO,
                BigDecimal.ZERO, Invoice.ORIGIN_SII, TransactionType.SALE, Collections.emptyList())));
    }

    private JsonNode pay(UUID invoiceId, LocalDate date, long amount, String account, ResultMatcher expected)
            throws Exception {
        String body = objectMapper.writeValueAsString(java.util.Map.of("invoiceId", invoiceId.toString(),
                "fecha", date.toString(), "monto", amount, "cuenta", account));
        String json = mockMvc.perform(post("/api/v1/accounting/ledger/partners/payments")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(expected).andReturn().getResponse().getContentAsString();
        return json.isBlank() ? null : objectMapper.readTree(json);
    }
}
