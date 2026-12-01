package com.casrusil.siierpai.modules.accounting.integration;

import com.casrusil.siierpai.modules.accounting.application.service.EightColumnBalanceService;
import com.casrusil.siierpai.modules.accounting.application.service.EightColumnBalanceService.EightColumnBalance;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountRepository;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.accounting.infrastructure.seed.ChileanChartOfAccountsSeeder;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.CreateInvoiceUseCase;
import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.sso.domain.model.User;
import com.casrusil.siierpai.modules.sso.domain.model.UserRole;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import com.casrusil.siierpai.modules.sso.domain.port.out.UserRepository;
import com.casrusil.siierpai.modules.sso.infrastructure.security.JwtTokenProvider;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Asiento manual (crear, editar, reversar), cierre de período real y balance de
 * 8 columnas, por HTTP con JWT real.
 */
@AutoConfigureMockMvc
@Transactional
class AsientoManualYCierreIntegrationTest extends BaseIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @Autowired private CompanyRepository companyRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private AccountRepository accountRepository;
    @Autowired private AccountingEntryRepository entryRepository;
    @Autowired private CreateInvoiceUseCase createInvoiceUseCase;
    @Autowired private com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository invoiceRepository;
    @Autowired private EightColumnBalanceService eightColumnBalanceService;

    private CompanyId companyA;
    private String tokenAccountant;
    private String tokenSales;
    private String tokenB;

    @BeforeEach
    void seed() {
        String stamp = UUID.randomUUID().toString().substring(0, 8);
        companyA = companyRepository.save(Company.create("76111111-" + stamp.charAt(0), "Comercial Andes " + stamp,
                "a-" + stamp + "@example.com")).getId();
        CompanyId companyB = companyRepository.save(Company.create("77222222-" + stamp.charAt(1),
                "Servicios Bio " + stamp, "b-" + stamp + "@example.com")).getId();
        ChileanChartOfAccountsSeeder.seedAccountsForCompany(companyA, accountRepository);
        ChileanChartOfAccountsSeeder.seedAccountsForCompany(companyB, accountRepository);
        User accountant = userRepository.save(User.create("acc-" + stamp + "@example.com", "Contador", "x",
                UserRole.ACCOUNTANT, companyA));
        User sales = userRepository.save(User.create("sales-" + stamp + "@example.com", "Ventas", "x",
                UserRole.SALES, companyA));
        User adminB = userRepository.save(User.create("admin-b-" + stamp + "@example.com", "Admin B", "x",
                UserRole.ADMIN, companyB));
        tokenAccountant = jwtTokenProvider.generateToken(accountant.getId(), companyA, UserRole.ACCOUNTANT);
        tokenSales = jwtTokenProvider.generateToken(sales.getId(), companyA, UserRole.SALES);
        tokenB = jwtTokenProvider.generateToken(adminB.getId(), companyB, UserRole.ADMIN);
    }

    @Test
    void asientoManual_creaEditaYReversa() throws Exception {
        String id = createEntry("2026-11-04", 500_000, "110101", "310101");

        // descuadrado → 400; cuenta inexistente → 400
        mockMvc.perform(as(tokenAccountant, post("/api/v1/accounting/entries"))
                .content(body("2026-11-04", "Descuadrado", "110101", 100, 0, "310101", 0, 90)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(as(tokenAccountant, post("/api/v1/accounting/entries"))
                .content(body("2026-11-04", "Cuenta falsa", "999999", 100, 0, "310101", 0, 100)))
                .andExpect(status().isBadRequest());

        // editar mientras el período está abierto
        mockMvc.perform(as(tokenAccountant, put("/api/v1/accounting/entries/{id}", id))
                .content(body("2026-11-05", "Aporte corregido", "110101", 450_000, 0, "310101", 0, 450_000)))
                .andExpect(status().isOk());
        AccountingEntry edited = entryRepository.findById(companyA, UUID.fromString(id)).orElseThrow();
        assertThat(edited.getTotalDebit()).isEqualByComparingTo("450000");
        assertThat(edited.getEntryDate()).isEqualTo(LocalDate.of(2026, 11, 5));

        // reversar: asiento espejo + original marcado
        mockMvc.perform(as(tokenAccountant, post("/api/v1/accounting/entries/{id}/reverse", id)))
                .andExpect(status().isCreated());
        assertThat(entryRepository.findById(companyA, UUID.fromString(id)).orElseThrow().getStatus())
                .isEqualTo("REVERSED");
        assertThat(entryRepository.findByReference(companyA, "REVERSAL", id)).hasSize(1);
        mockMvc.perform(as(tokenAccountant, post("/api/v1/accounting/entries/{id}/reverse", id)))
                .andExpect(status().isConflict());
        mockMvc.perform(as(tokenAccountant, put("/api/v1/accounting/entries/{id}", id))
                .content(body("2026-11-05", "x", "110101", 1, 0, "310101", 0, 1)))
                .andExpect(status().isConflict());
    }

    @Test
    void otraEmpresaYRolSinPermiso_noVenNiCreanAsientos() throws Exception {
        String id = createEntry("2026-11-04", 1_000, "110101", "310101");
        mockMvc.perform(as(tokenB, get("/api/v1/accounting/entries/{id}", id))).andExpect(status().isNotFound());
        mockMvc.perform(as(tokenB, post("/api/v1/accounting/entries/{id}/reverse", id)))
                .andExpect(status().isNotFound());
        mockMvc.perform(as(tokenSales, post("/api/v1/accounting/entries"))
                .content(body("2026-11-04", "x", "110101", 1, 0, "310101", 0, 1)))
                .andExpect(status().isForbidden());
    }

    @Test
    void cierreDePeriodo_auditaDatosRealesYLuegoBloqueaCambios() throws Exception {
        String id = createEntry("2026-10-10", 10_000, "110101", "310101");

        JsonNode audit = objectMapper.readTree(mockMvc.perform(as(tokenAccountant, post("/api/v1/period-close/audit"))
                .content("{\"year\":2026,\"month\":10}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(audit.get("readyToClose").asBoolean()).isTrue();
        assertThat(audit.toString()).doesNotContain("99432").doesNotContain("$50,000");

        mockMvc.perform(as(tokenAccountant, post("/api/v1/period-close/execute"))
                .content("{\"year\":2026,\"month\":10}"))
                .andExpect(status().isNoContent());

        // período cerrado: no se crea, edita ni reversa en él
        mockMvc.perform(as(tokenAccountant, post("/api/v1/accounting/entries"))
                .content(body("2026-10-15", "Tarde", "110101", 1, 0, "310101", 0, 1)))
                .andExpect(status().isConflict());
        mockMvc.perform(as(tokenAccountant, put("/api/v1/accounting/entries/{id}", id))
                .content(body("2026-10-10", "x", "110101", 2, 0, "310101", 0, 2)))
                .andExpect(status().isConflict());
        // cerrar dos veces: el auditor lo reporta como bloqueante
        JsonNode again = objectMapper.readTree(mockMvc.perform(as(tokenAccountant, post("/api/v1/period-close/audit"))
                .content("{\"year\":2026,\"month\":10}"))
                .andReturn().getResponse().getContentAsString());
        assertThat(again.get("readyToClose").asBoolean()).isFalse();
    }

    @Test
    void cierreDePeriodo_bloqueaSiUnaVentaEmitidaEsperaAlSii() throws Exception {
        CompanyContext.runInCompanyContext(companyA, () -> {
            Invoice emitted = Invoice.create(companyA, InvoiceType.FACTURA_ELECTRONICA, 900L, "76111111-6",
                    "78333333-3", "Comercial Andes", LocalDate.of(2026, 9, 3), new BigDecimal("1000"),
                    new BigDecimal("190"), new BigDecimal("1190"), BigDecimal.ZERO, BigDecimal.ZERO,
                    com.casrusil.siierpai.modules.accounting.application.service.DocumentAccountingService.ORIGIN_EMISSION,
                    TransactionType.SALE, Collections.emptyList());
            Invoice saved = createInvoiceUseCase.createInvoice(emitted);
            saved.markAsSent("TRACK-1", java.time.LocalDateTime.now());
            invoiceRepository.save(saved);
        });
        // emitida y enviada: sin asiento hasta que el SII acepte
        assertThat(entryRepository.findByCompanyId(companyA)).isEmpty();

        JsonNode audit = objectMapper.readTree(mockMvc.perform(as(tokenAccountant, post("/api/v1/period-close/audit"))
                .content("{\"year\":2026,\"month\":9}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(audit.get("readyToClose").asBoolean()).isFalse();
        assertThat(audit.get("issuesFound").toString()).contains("sin aceptación");
    }

    @Test
    void balanceDe8Columnas_cuadraConFacturasYAsientoManual() throws Exception {
        CompanyContext.runInCompanyContext(companyA, () -> {
            createInvoiceUseCase.createInvoice(Invoice.create(companyA, InvoiceType.FACTURA_ELECTRONICA, 101L,
                    "76111111-6", "78333333-3", "Cliente Uno Ltda", LocalDate.of(2026, 11, 3),
                    new BigDecimal("1000000"), new BigDecimal("190000"), new BigDecimal("1190000"), BigDecimal.ZERO,
                    BigDecimal.ZERO, Invoice.ORIGIN_MANUAL, TransactionType.SALE, Collections.emptyList()));
            createInvoiceUseCase.createInvoice(Invoice.create(companyA, InvoiceType.FACTURA_ELECTRONICA, 5001L,
                    "79444444-7", "76111111-6", "Proveedor Sur SA", LocalDate.of(2026, 11, 5),
                    new BigDecimal("1200000"), new BigDecimal("228000"), new BigDecimal("1428000"), BigDecimal.ZERO,
                    BigDecimal.ZERO, Invoice.ORIGIN_SII, TransactionType.PURCHASE, Collections.emptyList()));
        });
        createEntry("2026-11-04", 500_000, "110101", "310101");
        // reclasifica la compra de "por clasificar" a gasto (resultado)
        createEntry("2026-11-30", 1_200_000, "5298", "110399");

        EightColumnBalance balance = eightColumnBalanceService.generate(companyA, LocalDate.of(2026, 11, 1),
                LocalDate.of(2026, 11, 30));

        assertThat(balance.balanced()).isTrue();
        assertThat(balance.totals().debits()).isEqualByComparingTo("4318000");
        // ventas 1.000.000 − gasto 1.200.000 = pérdida 200.000
        assertThat(balance.result()).isEqualByComparingTo("-200000");

        mockMvc.perform(as(tokenAccountant, get("/api/v1/accounting/balance-8-columns")
                .param("from", "2026-11-01").param("to", "2026-11-30"))).andExpect(status().isOk());
    }

    private String createEntry(String date, long amount, String debitAccount, String creditAccount) throws Exception {
        String json = mockMvc.perform(as(tokenAccountant, post("/api/v1/accounting/entries"))
                .content(body(date, "Asiento de prueba", debitAccount, amount, 0, creditAccount, 0, amount)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(json).get("id").asText();
    }

    private static String body(String date, String description, String a1, long d1, long c1, String a2, long d2,
            long c2) {
        return String.format("{\"date\":\"%s\",\"description\":\"%s\",\"lines\":["
                + "{\"accountCode\":\"%s\",\"debit\":%d,\"credit\":%d},"
                + "{\"accountCode\":\"%s\",\"debit\":%d,\"credit\":%d}]}", date, description, a1, d1, c1, a2, d2, c2);
    }

    private static MockHttpServletRequestBuilder as(String token, MockHttpServletRequestBuilder builder) {
        return builder.header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON);
    }
}
