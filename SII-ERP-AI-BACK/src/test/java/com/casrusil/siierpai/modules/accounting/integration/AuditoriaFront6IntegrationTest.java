package com.casrusil.siierpai.modules.accounting.integration;

import com.casrusil.siierpai.modules.accounting.application.service.InvoiceDueDatePolicy;
import com.casrusil.siierpai.modules.accounting.application.service.PartnerLedgerService;
import com.casrusil.siierpai.modules.accounting.domain.dto.PartnerSummaryDTO;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.model.EntryType;
import com.casrusil.siierpai.modules.accounting.domain.model.PartnerType;
import com.casrusil.siierpai.modules.accounting.domain.service.AccountingEntryService;
import com.casrusil.siierpai.modules.financial_shield.application.service.FinancialShieldService;
import com.casrusil.siierpai.modules.financial_shield.domain.model.CashFlowHealth;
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
import com.casrusil.siierpai.modules.treasury.domain.port.in.TreasuryAiPredictorUseCase;
import com.casrusil.siierpai.modules.treasury.domain.port.in.TreasuryAiPredictorUseCase.AiForecastReport;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.infrastructure.context.CompanyContext;
import com.casrusil.siierpai.shared.test.BaseIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Errores de backend de {@code coordinacion/AUDITORIA-FRONT-6.md}: B33 (vencimiento
 * guardado), B34 (tesorería sin documentos sin asiento), B30 (Escudo Financiero con la
 * proyección real) y F35 (409 del SII con código y mensaje en español).
 */
@AutoConfigureMockMvc
@Transactional
class AuditoriaFront6IntegrationTest extends BaseIntegrationTest {

    private static final String CLIENTE = "78333333-3";
    private static final String PROVEEDOR = "79444444-7";

    @Autowired private CompanyRepository companyRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @Autowired private MockMvc mockMvc;
    @Autowired private CreateInvoiceUseCase createInvoiceUseCase;
    @Autowired private InvoiceRepository invoiceRepository;
    @Autowired private AccountingEntryService accountingEntryService;
    @Autowired private PartnerLedgerService partnerLedgerService;
    @Autowired private TreasuryAiPredictorUseCase treasury;
    @Autowired private FinancialShieldService financialShield;

    private CompanyId company;
    private String ownRut;
    private String stamp;
    private final LocalDate today = LocalDate.now();

    @BeforeEach
    void seed() {
        stamp = UUID.randomUUID().toString().substring(0, 8);
        ownRut = "76666666-" + stamp.charAt(0);
        company = companyRepository.save(Company.create(ownRut, "Auditoria v6 " + stamp,
                "v6-" + stamp + "@example.com")).getId();
    }

    // ---------------------------------------------------------------- B33

    @Test
    void b33_facturaNuevaSinVencimiento_guardaEmisionMas30Dias() {
        Invoice saved = inCompany(() -> sale(101, today, 1_000_000, 190_000, 1_190_000));

        assertThat(saved.getDueDate()).isEqualTo(today.plusDays(30));
        assertThat(saved.getDueDateSource()).isEqualTo(InvoiceDueDatePolicy.SOURCE_PAYMENT_TERM);

        Invoice reloaded = invoiceRepository.findById(saved.getId()).orElseThrow();
        assertThat(reloaded.getDueDate()).isEqualTo(today.plusDays(30));
        assertThat(reloaded.getDueDateSource()).isEqualTo(InvoiceDueDatePolicy.SOURCE_PAYMENT_TERM);
    }

    @Test
    void b33_compraSinVencimiento_tambienVenceA30Dias() {
        Invoice saved = inCompany(() -> purchase(5001, today, 1_200_000, 228_000, 1_428_000));
        assertThat(invoiceRepository.findById(saved.getId()).orElseThrow().getDueDate())
                .isEqualTo(today.plusDays(30));
    }

    @Test
    void b33_vencimientoDelDocumentoSeRespeta() {
        LocalDate fchVenc = today.plusDays(10);
        Invoice withDue = new Invoice(UUID.randomUUID(), company,
                InvoiceType.FACTURA_ELECTRONICA, 102L, ownRut, CLIENTE, "Cliente Uno Ltda", today, fchVenc,
                new BigDecimal("100000"), new BigDecimal("19000"), new BigDecimal("119000"), BigDecimal.ZERO,
                BigDecimal.ZERO, Invoice.ORIGIN_SII, TransactionType.SALE, PaymentStatus.PENDING,
                Collections.emptyList(), "CLP");
        Invoice saved = inCompany(() -> createInvoiceUseCase.createInvoice(withDue));

        Invoice reloaded = invoiceRepository.findById(saved.getId()).orElseThrow();
        assertThat(reloaded.getDueDate()).isEqualTo(fchVenc);
        assertThat(reloaded.getDueDateSource()).isEqualTo(InvoiceDueDatePolicy.SOURCE_DOCUMENT);
    }

    // ---------------------------------------------------------------- B34

    @Test
    void b34_tesoreriaNoSumaDocumentosSinAsiento_yLosInformaAparte() {
        inCompany(() -> sale(101, today, 1_000_000, 190_000, 1_190_000));
        // Folio 201 emitido por el sistema y aún no aceptado por el SII: sin asiento.
        Invoice emitted = invoiceRepository.save(Invoice.create(company, InvoiceType.FACTURA_ELECTRONICA, 201L,
                ownRut, "77777777-7", "Cliente Tres SpA", today, new BigDecimal("300000"),
                new BigDecimal("57000"), new BigDecimal("357000"), BigDecimal.ZERO, BigDecimal.ZERO,
                Invoice.ORIGIN_DTE_EMISSION, TransactionType.SALE, Collections.emptyList()));
        assertThat(emitted.getId()).isNotNull();

        AiForecastReport forecast = treasury.predictCashFlow(company, 30);

        // Por cobrar = el mismo total que cuentas corrientes (solo lo contabilizado).
        BigDecimal ledgerReceivables = partnerLedgerService.getSummaries(company, PartnerType.CUSTOMER).stream()
                .map(PartnerSummaryDTO::totalDebt).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(ledgerReceivables).isEqualByComparingTo("1190000");
        assertThat(forecast.expectedInflows()).isEqualByComparingTo(ledgerReceivables);
        assertThat(forecast.predictedLiquidity()).isEqualByComparingTo("1190000");

        assertThat(forecast.unpostedReceivables()).isEqualByComparingTo("357000");
        assertThat(forecast.unpostedPayables()).isEqualByComparingTo("0");
        assertThat(forecast.unpostedDocuments()).isEqualTo(1);
        assertThat(forecast.riskAlerts()).anyMatch(a -> a.startsWith("1 documento sin contabilizar (por cobrar $357.000)"));
    }

    // ---------------------------------------------------------------- B30

    @Test
    void b30_escudoFinanciero_coincideConLaProyeccionDeTesoreria() {
        inCompany(() -> {
            sale(101, today, 1_000_000, 190_000, 1_190_000);
            purchase(5001, today, 1_200_000, 228_000, 1_428_000);
            cash(today, "Aporte de caja chica", "110101", "110201", 500_000);
            return null;
        });

        AiForecastReport forecast = treasury.predictCashFlow(company, 30);
        CashFlowHealth health = financialShield.analyzeHealth(company);

        assertThat(health.dataAvailable()).isTrue();
        assertThat(health.projectedBalance30Days()).isEqualByComparingTo(forecast.predictedLiquidity());
        // Caja 500.000 − Banco 500.000 = 0 hoy; +1.190.000 − 1.428.000 al día 30 = −238.000.
        assertThat(health.currentBalance()).isEqualByComparingTo("0");
        assertThat(health.projectedBalance30Days()).isEqualByComparingTo("-238000");
        assertThat(health.status()).isEqualTo(CashFlowHealth.HealthStatus.CRITICAL);
        assertThat(health.runwayEnd()).isEqualTo(today.plusDays(30));
        assertThat(health.minimumBalance30Days()).isEqualByComparingTo("-238000");
        // Sin registros de huella no hay pasaporte verde: la oferta es factoring, sin tasas inventadas.
        assertThat(health.greenScore().level()).isEqualTo("SIN_DATOS");
        assertThat(health.offers()).singleElement()
                .satisfies(o -> assertThat(o.ctaAction()).isEqualTo("ACTION_FACTORING"));
    }

    @Test
    void b30_escudoFinanciero_sinDatos_noDevuelveCero() {
        CashFlowHealth health = financialShield.analyzeHealth(company);

        assertThat(health.status()).isEqualTo(CashFlowHealth.HealthStatus.INSUFFICIENT_DATA);
        assertThat(health.dataAvailable()).isFalse();
        assertThat(health.projectedBalance30Days()).isNull();
        assertThat(health.message()).startsWith("Sin datos suficientes");
    }

    // ---------------------------------------------------------------- F35

    @Test
    void f35_auditoriaSiiSinToken_409ConCodigoYMensajeEnEspanol() throws Exception {
        User admin = userRepository.save(User.create("v6-" + stamp + "@example.com", "Admin", "x",
                UserRole.ADMIN, company));
        String token = jwtTokenProvider.generateToken(admin.getId(), company, UserRole.ADMIN);

        mockMvc.perform(get("/api/v1/accounting/audit/sii-mirror").param("month", "12").param("year", "2026")
                .header("Authorization", "Bearer " + token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("SII_TOKEN_MISSING"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.startsWith(
                        "No hay una sesión activa con el SII")));
    }

    // ----------------------------------------------------------------

    private Invoice sale(long folio, LocalDate date, long net, long tax, long total) {
        return createInvoiceUseCase.createInvoice(Invoice.create(company, InvoiceType.FACTURA_ELECTRONICA, folio,
                ownRut, CLIENTE, "Cliente Uno Ltda", date, BigDecimal.valueOf(net), BigDecimal.valueOf(tax),
                BigDecimal.valueOf(total), BigDecimal.ZERO, BigDecimal.ZERO, Invoice.ORIGIN_SII,
                TransactionType.SALE, Collections.emptyList()));
    }

    private Invoice purchase(long folio, LocalDate date, long net, long tax, long total) {
        return createInvoiceUseCase.createInvoice(Invoice.create(company, InvoiceType.FACTURA_ELECTRONICA, folio,
                PROVEEDOR, ownRut, "Proveedor Sur SA", date, BigDecimal.valueOf(net), BigDecimal.valueOf(tax),
                BigDecimal.valueOf(total), BigDecimal.ZERO, BigDecimal.ZERO, Invoice.ORIGIN_SII,
                TransactionType.PURCHASE, Collections.emptyList()));
    }

    private void cash(LocalDate date, String description, String debitAccount, String creditAccount, long amount) {
        BigDecimal value = BigDecimal.valueOf(amount);
        accountingEntryService.recordEntry(new AccountingEntry(company, date, description, null, "TREASURY",
                null, null, null, null, "POSTED",
                List.of(AccountingEntryLine.debit(debitAccount, "Cuenta " + debitAccount, value),
                        AccountingEntryLine.credit(creditAccount, "Cuenta " + creditAccount, value)),
                EntryType.NORMAL));
    }

    private <T> T inCompany(Callable<T> call) {
        try {
            return ScopedValue.where(CompanyContext.COMPANY_ID, company).call(call);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
