package com.casrusil.siierpai.modules.accounting.integration;

import com.casrusil.siierpai.modules.accounting.application.service.ReclassificationService;
import com.casrusil.siierpai.modules.accounting.application.service.ReclassificationService.PendingAccount;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.model.ClosedPeriod;
import com.casrusil.siierpai.modules.accounting.domain.model.EntryType;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountRepository;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.accounting.infrastructure.seed.ChileanChartOfAccountsSeeder;
import com.casrusil.siierpai.modules.accounting.domain.port.out.ClosedPeriodRepository;
import com.casrusil.siierpai.modules.accounting.domain.service.AccountingEntryService;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * H3: reclasificación asistida de 4299 Ingresos por clasificar y 5299 Gastos por
 * clasificar por la API (con JWT real y empresa del token), y comprobación de que
 * POST /payroll/employees y POST /fixed-assets funcionan.
 */
@AutoConfigureMockMvc
@Transactional
class ReclasificacionIntegrationTest extends BaseIntegrationTest {

    private static final String BASE = "/api/v1/accounting/reclassifications";

    @Autowired private CompanyRepository companyRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @Autowired private MockMvc mockMvc;
    @Autowired private AccountingEntryService accountingEntryService;
    @Autowired private AccountingEntryRepository entryRepository;
    @Autowired private ClosedPeriodRepository closedPeriodRepository;
    @Autowired private ReclassificationService reclassificationService;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private AccountRepository accountRepository;

    private CompanyId company;
    private User accountant;
    private String token;
    private String stamp;
    private final LocalDate today = LocalDate.now();

    @BeforeEach
    void seed() {
        stamp = UUID.randomUUID().toString().substring(0, 8);
        company = newCompany("A");
        accountant = userRepository.save(User.create("h3-" + stamp + "@example.com", "Contador", "x",
                UserRole.ACCOUNTANT, company));
        token = jwtTokenProvider.generateToken(accountant.getId(), company, UserRole.ACCOUNTANT);
    }

    // ---------------------------------------------------------------- listar

    @Test
    void listaPendientes_de4299y5299_conMontoYPeriodo() throws Exception {
        AccountingEntry ingreso = cash(company, today, "Depósito sin identificar", "110101", "4299", 500_000);
        AccountingEntry gasto = cash(company, today, "Pago en efectivo sin respaldo", "5299", "110101", 200_000);

        JsonNode body = json(mockMvc.perform(get(BASE + "/pending").header("Authorization", bearer(token)))
                .andExpect(status().isOk()));

        assertThat(body).hasSize(2);
        JsonNode income = body.get(0);
        assertThat(income.get("accountCode").asText()).isEqualTo("4299");
        assertThat(income.get("pendingTotal").decimalValue()).isEqualByComparingTo("500000");
        assertThat(income.get("balance").decimalValue()).isEqualByComparingTo("500000");
        assertThat(income.get("items")).hasSize(1);
        assertThat(income.get("items").get(0).get("entryId").asText()).isEqualTo(ingreso.getId().toString());
        assertThat(income.get("items").get(0).get("periodClosed").asBoolean()).isFalse();

        JsonNode expense = body.get(1);
        assertThat(expense.get("accountCode").asText()).isEqualTo("5299");
        assertThat(expense.get("items").get(0).get("entryId").asText()).isEqualTo(gasto.getId().toString());
        assertThat(expense.get("items").get(0).get("pendingAmount").decimalValue()).isEqualByComparingTo("200000");

        mockMvc.perform(get(BASE + "/pending").param("accountCode", "5299").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].accountCode").value("5299"));
        mockMvc.perform(get(BASE + "/pending").param("accountCode", "110101").header("Authorization", bearer(token)))
                .andExpect(status().isBadRequest());
    }

    // ---------------------------------------------------------------- reclasificar

    @Test
    void reclasifica4299_aOtrosIngresos_conPartidaDobleYSinPendiente() throws Exception {
        AccountingEntry ingreso = cash(company, today, "Depósito sin identificar", "110101", "4299", 500_000);

        JsonNode entry = json(reclassify(token, "{\"sourceEntryId\":\"" + ingreso.getId()
                + "\",\"targetAccountCode\":\"4201\"}").andExpect(status().isCreated()));

        assertThat(entry.get("referenceType").asText()).isEqualTo("RECLASSIFICATION");
        assertThat(entry.get("referenceId").asText()).isEqualTo(ingreso.getId().toString());
        assertThat(entry.get("entryDate").asText()).isEqualTo(today.toString());
        JsonNode lines = entry.get("lines");
        assertThat(lines).hasSize(2);
        assertThat(lines.get(0).get("accountCode").asText()).isEqualTo("4299");
        assertThat(lines.get(0).get("debit").decimalValue()).isEqualByComparingTo("500000");
        assertThat(lines.get(1).get("accountCode").asText()).isEqualTo("4201");
        assertThat(lines.get(1).get("credit").decimalValue()).isEqualByComparingTo("500000");

        // Quedó en la empresa de la sesión y la cuenta transitoria queda en cero.
        AccountingEntry saved = entryRepository.findById(company, UUID.fromString(entry.get("id").asText()))
                .orElseThrow();
        assertThat(saved.getCompanyId()).isEqualTo(company);
        PendingAccount income = reclassificationService.listPending(company, "4299").get(0);
        assertThat(income.items()).isEmpty();
        assertThat(income.balance()).isEqualByComparingTo("0");

        // Reclasificarlo otra vez: ya no está pendiente.
        reclassify(token, "{\"sourceEntryId\":\"" + ingreso.getId() + "\",\"targetAccountCode\":\"4201\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("RECLASSIFICATION_NOT_PENDING"));
    }

    @Test
    void reclasifica5299_parcial_yRechazaExcesoConMontoEnClp() throws Exception {
        AccountingEntry gasto = cash(company, today, "Pago en efectivo sin respaldo", "5299", "110101", 200_000);

        JsonNode entry = json(reclassify(token, "{\"sourceEntryId\":\"" + gasto.getId()
                + "\",\"targetAccountCode\":\"5298\",\"amount\":50000,\"description\":\"Útiles de aseo\"}")
                .andExpect(status().isCreated()));
        assertThat(entry.get("description").asText()).isEqualTo("Útiles de aseo");
        assertThat(entry.get("lines").get(0).get("accountCode").asText()).isEqualTo("5298");
        assertThat(entry.get("lines").get(0).get("debit").decimalValue()).isEqualByComparingTo("50000");
        assertThat(entry.get("lines").get(1).get("accountCode").asText()).isEqualTo("5299");
        assertThat(entry.get("lines").get(1).get("credit").decimalValue()).isEqualByComparingTo("50000");

        var item = reclassificationService.listPending(company, "5299").get(0).items().get(0);
        assertThat(item.originalAmount()).isEqualByComparingTo("200000");
        assertThat(item.reclassifiedAmount()).isEqualByComparingTo("50000");
        assertThat(item.pendingAmount()).isEqualByComparingTo("150000");

        reclassify(token, "{\"sourceEntryId\":\"" + gasto.getId()
                + "\",\"targetAccountCode\":\"5298\",\"amount\":200000}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("RECLASSIFICATION_EXCEEDS_PENDING"))
                .andExpect(jsonPath("$.message").value(containsString("$200.000")))
                .andExpect(jsonPath("$.message").value(containsString("$150.000")));
        reclassify(token, "{\"sourceEntryId\":\"" + gasto.getId()
                + "\",\"targetAccountCode\":\"5298\",\"amount\":0}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("RECLASSIFICATION_INVALID_AMOUNT"));
    }

    @Test
    void cuentaDestinoInvalida_422ConCodigo() throws Exception {
        AccountingEntry gasto = cash(company, today, "Gasto", "5299", "110101", 10_000);
        for (String target : List.of("4299", "5299", "110399", "999999", "")) {
            reclassify(token, "{\"sourceEntryId\":\"" + gasto.getId() + "\",\"targetAccountCode\":\"" + target
                    + "\"}")
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.errorCode").value("RECLASSIFICATION_INVALID_TARGET"));
        }
        assertThat(reclassificationService.listPending(company, "5299").get(0).pendingTotal())
                .isEqualByComparingTo("10000");
    }

    @Test
    void periodoCerrado_409_yConFechaDeUnPeriodoAbiertoSePuede() throws Exception {
        LocalDate old = today.minusMonths(2).withDayOfMonth(10);
        AccountingEntry gasto = cash(company, old, "Gasto de hace dos meses", "5299", "110101", 80_000);
        closedPeriodRepository.save(new ClosedPeriod(company, YearMonth.from(old), accountant.getId(),
                BigDecimal.ZERO));

        assertThat(reclassificationService.listPending(company, "5299").get(0).items().get(0).periodClosed())
                .isTrue();
        reclassify(token, "{\"sourceEntryId\":\"" + gasto.getId() + "\",\"targetAccountCode\":\"5298\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("RECLASSIFICATION_PERIOD_CLOSED"))
                .andExpect(jsonPath("$.message").value(containsString("está cerrado")));

        reclassify(token, "{\"sourceEntryId\":\"" + gasto.getId() + "\",\"targetAccountCode\":\"5298\",\"date\":\""
                + today + "\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.entryDate").value(today.toString()));
    }

    @Test
    void reversarReclasificacion_vuelveAPendiente_yNoDosVeces() throws Exception {
        AccountingEntry ingreso = cash(company, today, "Depósito", "110101", "4299", 300_000);
        JsonNode entry = json(reclassify(token, "{\"sourceEntryId\":\"" + ingreso.getId()
                + "\",\"targetAccountCode\":\"4201\"}").andExpect(status().isCreated()));
        String id = entry.get("id").asText();

        mockMvc.perform(post(BASE + "/" + id + "/reverse").header("Authorization", bearer(token)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.referenceType").value("REVERSAL"))
                .andExpect(jsonPath("$.referenceId").value(id));

        PendingAccount income = reclassificationService.listPending(company, "4299").get(0);
        assertThat(income.items()).hasSize(1);
        assertThat(income.pendingTotal()).isEqualByComparingTo("300000");
        assertThat(income.balance()).isEqualByComparingTo("300000");

        mockMvc.perform(post(BASE + "/" + id + "/reverse").header("Authorization", bearer(token)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("RECLASSIFICATION_NOT_REVERSIBLE"));
        mockMvc.perform(post(BASE + "/" + ingreso.getId() + "/reverse").header("Authorization", bearer(token)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("RECLASSIFICATION_NOT_REVERSIBLE"));
    }

    // ---------------------------------------------------------------- empresas y roles

    @Test
    void otraEmpresa_noVeNiReclasificaLosMovimientos() throws Exception {
        AccountingEntry ingresoA = cash(company, today, "Depósito de A", "110101", "4299", 700_000);
        CompanyId other = newCompany("B");
        User accountantB = userRepository.save(User.create("h3b-" + stamp + "@example.com", "Contador B", "x",
                UserRole.ACCOUNTANT, other));
        String tokenB = jwtTokenProvider.generateToken(accountantB.getId(), other, UserRole.ACCOUNTANT);

        mockMvc.perform(get(BASE + "/pending").header("Authorization", bearer(tokenB)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].items.length()").value(0))
                .andExpect(jsonPath("$[1].items.length()").value(0));
        reclassify(tokenB, "{\"sourceEntryId\":\"" + ingresoA.getId() + "\",\"targetAccountCode\":\"4201\"}")
                .andExpect(status().isNotFound());

        assertThat(reclassificationService.listPending(company, "4299").get(0).pendingTotal())
                .isEqualByComparingTo("700000");
    }

    @Test
    void ventas_noPuedeReclasificar() throws Exception {
        User sales = userRepository.save(User.create("h3s-" + stamp + "@example.com", "Ventas", "x",
                UserRole.SALES, company));
        String salesToken = jwtTokenProvider.generateToken(sales.getId(), company, UserRole.SALES);
        mockMvc.perform(get(BASE + "/pending").header("Authorization", bearer(salesToken)))
                .andExpect(status().isForbidden());
    }

    // ---------------------------------------------------------------- altas existentes

    @Test
    void altaDeActivoFijo_funciona_yValidaCampos() throws Exception {
        mockMvc.perform(post("/api/v1/fixed-assets").header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Camioneta\",\"category\":\"vehicle\",\"purchaseValue\":12000000,"
                        + "\"purchaseDate\":\"" + today + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Camioneta"))
                .andExpect(jsonPath("$.category").value("VEHICLE"));
        mockMvc.perform(get("/api/v1/fixed-assets").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        mockMvc.perform(post("/api/v1/fixed-assets").header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Sin valor\",\"category\":\"OTHER\",\"purchaseDate\":\"" + today + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("El valor de compra debe ser mayor que cero."));
    }

    @Test
    void altaYEdicionDeEmpleado_funcionaParaAdmin_yContadorNoTieneAcceso() throws Exception {
        User admin = userRepository.save(User.create("h3a-" + stamp + "@example.com", "Admin", "x",
                UserRole.ADMIN, company));
        String adminToken = jwtTokenProvider.generateToken(admin.getId(), company, UserRole.ADMIN);
        String employee = "{\"rut\":\"12345678-5\",\"fullName\":\"Ana Pérez\",\"baseSalary\":800000,"
                + "\"afp\":\"Habitat\",\"healthSystem\":\"Fonasa\",\"hireDate\":\"" + today + "\"}";

        JsonNode created = json(mockMvc.perform(post("/api/v1/payroll/employees")
                .header("Authorization", bearer(adminToken)).contentType(MediaType.APPLICATION_JSON)
                .content(employee)).andExpect(status().isCreated()));
        long id = created.get("id").asLong();

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .put("/api/v1/payroll/employees/" + id).header("Authorization", bearer(adminToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content(employee.replace("800000", "900000")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.baseSalary").value(900000));

        // Remuneraciones es de ADMIN y HR (MATRIZ-PERMISOS): el contador recibe 403.
        mockMvc.perform(post("/api/v1/payroll/employees").header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON).content(employee))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/payroll/payslips").param("year", "2020").param("month", "1")
                .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    // ----------------------------------------------------------------

    private CompanyId newCompany(String suffix) {
        String rut = "7" + (int) (Math.random() * 9_000_000 + 1_000_000) + "-" + suffix.charAt(0);
        CompanyId id = companyRepository.save(Company.create(rut, "Reclasificación " + suffix + " " + stamp,
                "h3-" + suffix + "-" + stamp + "@example.com")).getId();
        if (accountRepository.findByCode(id, "4299").isEmpty()) {
            ChileanChartOfAccountsSeeder.seedAccountsForCompany(id, accountRepository);
        }
        return id;
    }

    private AccountingEntry cash(CompanyId companyId, LocalDate date, String description, String debitAccount,
            String creditAccount, long amount) {
        BigDecimal value = BigDecimal.valueOf(amount);
        AccountingEntry entry = new AccountingEntry(companyId, date, description, null, "TREASURY", null, null,
                null, null, "POSTED",
                List.of(AccountingEntryLine.debit(debitAccount, "Cuenta " + debitAccount, value),
                        AccountingEntryLine.credit(creditAccount, "Cuenta " + creditAccount, value)),
                EntryType.NORMAL);
        accountingEntryService.recordEntry(entry);
        return entry;
    }

    private ResultActions reclassify(String jwt, String body) throws Exception {
        return mockMvc.perform(post(BASE).header("Authorization", bearer(jwt))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private JsonNode json(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private static String bearer(String jwt) {
        return "Bearer " + jwt;
    }
}
