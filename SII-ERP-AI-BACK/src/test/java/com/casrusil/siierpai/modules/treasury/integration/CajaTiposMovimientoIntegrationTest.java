package com.casrusil.siierpai.modules.treasury.integration;

import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountRepository;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.accounting.infrastructure.seed.ChileanChartOfAccountsSeeder;
import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.sso.domain.model.User;
import com.casrusil.siierpai.modules.sso.domain.model.UserRole;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import com.casrusil.siierpai.modules.sso.domain.port.out.UserRepository;
import com.casrusil.siierpai.modules.sso.infrastructure.security.JwtTokenProvider;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.test.BaseIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Tipos de movimiento de caja contra PostgreSQL real (decisión del contador, auditoría v5):
 * el traspaso desde el banco no es ingreso (Caja / Banco, sin efecto en resultados ni en el
 * F29), el ingreso va a 4299 Ingresos por clasificar y el cierre lo advierte con el monto
 * formateado.
 */
@AutoConfigureMockMvc
class CajaTiposMovimientoIntegrationTest extends BaseIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @Autowired private CompanyRepository companyRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private AccountingEntryRepository accountingEntryRepository;
    @Autowired private AccountRepository accountRepository;
    @Autowired private TransactionTemplate transactionTemplate;

    private CompanyId companyId;
    private String adminToken;
    private final String today = LocalDate.now().toString();
    private final String period = YearMonth.now().toString();

    @BeforeEach
    void setUp() {
        String rut = randomRut();
        Company company = new Company(CompanyId.generate(), rut, "Caja Traspasos SpA",
                "caja-" + UUID.randomUUID() + "@example.com", true, java.time.Instant.now(), "Av. Prueba 1", null,
                "+56 2 2222 3333", null, true, "Comercio", "475201", "Santiago");
        companyId = companyRepository.save(company).getId();
        User admin = userRepository.save(User.create("admin-" + UUID.randomUUID() + "@example.com", "Admin",
                "$2a$10$AAAAAAAAAAAAAAAAAAAAAOhashDePruebaParaCajaTraspasosxxxxx", UserRole.ADMIN, companyId));
        adminToken = jwtTokenProvider.generateToken(admin.getId(), companyId, UserRole.ADMIN);
        transactionTemplate.executeWithoutResult(s -> ChileanChartOfAccountsSeeder.seedAccountsForCompany(companyId,
                accountRepository));
    }

    @Test
    void traspasoIngresoYEgresoConSuAsiento() throws Exception {
        // Aporte a caja chica desde el banco y depósito de caja al banco: traspasos.
        cash("Aporte de caja chica", "500000", "TRASPASO_BANCO", 200);
        cash("Depósito en el banco", "-100000", "TRASPASO_BANCO", 200);
        // Ingreso sin naturaleza definida y egreso; el egreso sin tipo, como un cliente antiguo.
        cash("Ingreso por clasificar", "30000", "INGRESO", 200);
        cash("Movilización", "-12500", null, 200);

        List<AccountingEntry> entries = new ArrayList<>(transactionTemplate.execute(
                s -> accountingEntryRepository.findByCompanyId(companyId)));
        assertThat(entries).hasSize(4);
        assertEntry(entries, "Aporte de caja chica", "110101", "500000", "110201");
        assertEntry(entries, "Depósito en el banco", "110201", "100000", "110101");
        assertEntry(entries, "Ingreso por clasificar", "110101", "30000", "4299");
        assertEntry(entries, "Movilización", "5299", "12500", "110101");

        // El listado devuelve el tipo de cada movimiento.
        JsonNode list = call(get("/api/v1/treasury/cash-entries"), null, 200);
        List<String> types = new ArrayList<>();
        list.forEach(n -> types.add(n.get("type").asText()));
        assertThat(types).containsExactlyInAnyOrder("TRASPASO_BANCO", "TRASPASO_BANCO", "INGRESO", "EGRESO");

        // Estado de resultados: los traspasos no tocan resultados; 4299 aparte.
        JsonNode income = call(get("/api/v1/reports/income-statement?from=" + YearMonth.now().atDay(1) + "&to="
                + YearMonth.now().atEndOfMonth()), null, 200);
        assertMoney("0", income.get("totalRevenue"));
        assertMoney("0", income.get("nonOperatingIncome"));
        assertMoney("30000", income.get("unclassifiedIncome"));
        assertMoney("12500", income.get("totalOperatingExpenses"));
        assertThat(income.get("warnings").toString()).contains("$30.000 en Ingresos por clasificar (4299)");

        // F29: ni el traspaso ni el ingreso de caja generan débito fiscal ni ventas.
        JsonNode f29 = call(get("/api/v1/accounting/f29?period=" + period), null, 200);
        assertMoney("0", f29.get("vatDebit"));
        assertMoney("0", f29.get("totalSalesTaxable"));

        // Cierre de mes: advierte cada cuenta por clasificar con el monto formateado.
        JsonNode audit = call(post("/api/v1/period-close/audit"), """
                {"year":%d,"month":%d}
                """.formatted(YearMonth.now().getYear(), YearMonth.now().getMonthValue()), 200);
        String warnings = audit.get("warnings").toString();
        assertThat(warnings).contains("Hay $30.000 en Ingresos por clasificar (4299)");
        assertThat(warnings).contains("Hay $12.500 en Gastos por clasificar (5299)");
        assertThat(warnings).doesNotContain("30000.00");
    }

    @Test
    void tipoDesconocidoOQueNoCalzaConElSignoResponde400() throws Exception {
        cash("x", "1000", "APORTE_MARCIANO", 400);
        cash("x", "-1000", "INGRESO", 400);
        cash("x", "1000", "EGRESO", 400);
        List<AccountingEntry> none = transactionTemplate.execute(
                s -> accountingEntryRepository.findByCompanyId(companyId));
        assertThat(none).isEmpty();
    }

    // ------------------------------------------------------------------ apoyo

    private void cash(String description, String amount, String type, int expected) throws Exception {
        String typeJson = type == null ? "" : ",\"type\":\"" + type + "\"";
        call(post("/api/v1/treasury/cash-entries"), """
                {"date":"%s","description":"%s","amount":%s,"category":"OTHER","currency":"CLP"%s}
                """.formatted(today, description, amount, typeJson), expected);
    }

    private static void assertEntry(List<AccountingEntry> entries, String description, String debitAccount,
            String amount, String creditAccount) {
        AccountingEntry entry = entries.stream().filter(e -> description.equals(e.getDescription())).findFirst()
                .orElseThrow(() -> new AssertionError("Sin asiento: " + description));
        assertThat(entry.getLines()).hasSize(2);
        AccountingEntryLine debit = entry.getLines().stream().filter(l -> l.debit().signum() > 0).findFirst()
                .orElseThrow();
        AccountingEntryLine credit = entry.getLines().stream().filter(l -> l.credit().signum() > 0).findFirst()
                .orElseThrow();
        assertEquals(debitAccount, debit.accountCode(), description);
        assertEquals(creditAccount, credit.accountCode(), description);
        assertThat(debit.debit()).isEqualByComparingTo(amount);
        assertThat(credit.credit()).isEqualByComparingTo(amount);
    }

    private static void assertMoney(String expected, JsonNode node) {
        assertThat(node.decimalValue()).as(node.toString()).isEqualByComparingTo(new BigDecimal(expected));
    }

    private JsonNode call(MockHttpServletRequestBuilder request, String body, int expected) throws Exception {
        request.header("Authorization", "Bearer " + adminToken);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        MvcResult result = mockMvc.perform(request).andReturn();
        String content = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertEquals(expected, result.getResponse().getStatus(), content);
        return content.isBlank() ? null : objectMapper.readTree(content);
    }

    private static String randomRut() {
        int body = ThreadLocalRandom.current().nextInt(60_000_000, 79_999_999);
        int sum = 0, factor = 2;
        for (int n = body; n > 0; n /= 10) {
            sum += (n % 10) * factor;
            factor = factor == 7 ? 2 : factor + 1;
        }
        int dv = 11 - (sum % 11);
        return body + "-" + (dv == 11 ? "0" : dv == 10 ? "K" : String.valueOf(dv));
    }
}
