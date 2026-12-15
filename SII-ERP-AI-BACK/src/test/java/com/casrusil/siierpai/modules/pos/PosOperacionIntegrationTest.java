package com.casrusil.siierpai.modules.pos;

import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountRepository;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.accounting.infrastructure.seed.ChileanChartOfAccountsSeeder;
import com.casrusil.siierpai.modules.accounting.application.service.DocumentAccountingService;
import com.casrusil.siierpai.modules.accounting.application.service.InvoiceDueDatePolicy;
import com.casrusil.siierpai.modules.integration_sii.support.SiiTestFixtures;
import com.casrusil.siierpai.modules.inventory.application.service.InventoryUseCase;
import com.casrusil.siierpai.modules.inventory.domain.dto.ProductRequest;
import com.casrusil.siierpai.modules.inventory.domain.dto.ProductResponse;
import com.casrusil.siierpai.modules.inventory.domain.dto.StockMovementRequest;
import com.casrusil.siierpai.modules.inventory.domain.dto.StockMovementResponse;
import com.casrusil.siierpai.modules.inventory.domain.model.MovementType;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.model.PaymentStatus;
import com.casrusil.siierpai.modules.invoicing.domain.port.out.InvoiceRepository;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Ronda P4 (B3) contra PostgreSQL real: la venta POS mueve stock, emite la
 * boleta y genera el asiento en una sola transacción; la orden de compra
 * recibida mueve stock y registra la cuenta por pagar; la tesorería y la
 * conciliación bancaria trabajan solo con datos reales.
 */
@AutoConfigureMockMvc
class PosOperacionIntegrationTest extends BaseIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @Autowired private CompanyRepository companyRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private InvoiceRepository invoiceRepository;
    @Autowired private AccountingEntryRepository accountingEntryRepository;
    @Autowired private InventoryUseCase inventoryUseCase;
    @Autowired private DocumentAccountingService documentAccountingService;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private AccountRepository accountRepository;

    private CompanyId companyId;
    private String rut;
    private String adminToken;
    private String salesToken;
    private String treasurerToken;
    private KeyPair cafKeys;

    @BeforeEach
    void setUp() throws Exception {
        rut = randomRut();
        companyId = newCompany(rut);
        String hash = "$2a$10$AAAAAAAAAAAAAAAAAAAAAOhashDePruebaParaB3PosOperacionxxxx";
        User admin = userRepository.save(User.create("admin-" + UUID.randomUUID() + "@example.com", "Admin", hash,
                UserRole.ADMIN, companyId));
        User sales = userRepository.save(User.create("ventas-" + UUID.randomUUID() + "@example.com", "Ventas", hash,
                UserRole.SALES, companyId));
        User treasurer = userRepository.save(User.create("tes-" + UUID.randomUUID() + "@example.com", "Tesorería",
                hash, UserRole.TREASURER, companyId));
        adminToken = jwtTokenProvider.generateToken(admin.getId(), companyId, UserRole.ADMIN);
        salesToken = jwtTokenProvider.generateToken(sales.getId(), companyId, UserRole.SALES);
        treasurerToken = jwtTokenProvider.generateToken(treasurer.getId(), companyId, UserRole.TREASURER);
        cafKeys = SiiTestFixtures.newRsaKeyPair();
        // Plan de cuentas estándar, como queda una empresa tras el onboarding.
        transactionTemplate.executeWithoutResult(s -> ChileanChartOfAccountsSeeder.seedAccountsForCompany(companyId,
                accountRepository));
    }

    // ------------------------------------------------------------------ POS

    @Test
    void ventaPosMueveStockEmiteBoletaYGeneraAsientoEnUnaTransaccion() throws Exception {
        uploadCaf(39, 1, 50);
        ProductResponse martillo = productWithStock("SKU-001", "Martillo carpintero", "11900", "75", "6000");

        JsonNode sale = call(post("/api/v1/pos/transactions"), salesToken, """
                {"posTerminalId":"CAJA-1","cashierName":"Ana","paymentMethod":"CASH",
                 "items":[{"productId":"%d","productName":"Martillo","quantity":2,"unitPrice":11900}]}
                """.formatted(martillo.getId()), 200);

        // Venta completa con su boleta y su asiento.
        assertEquals("COMPLETED", sale.get("status").asText());
        assertEquals(1, sale.get("boletaFolio").asLong());
        UUID boletaId = UUID.fromString(sale.get("boletaInvoiceId").asText());
        UUID entryId = UUID.fromString(sale.get("accountingEntryId").asText());

        // 1. Stock: 75 → 73, con su salida al costo medio.
        ProductResponse after = inCompany(() -> inventoryUseCase.getProduct(martillo.getId(), companyId.value().toString()));
        assertEquals(0, new BigDecimal("73").compareTo(after.getCurrentStock()));
        List<StockMovementResponse> movements = inCompany(() -> inventoryUseCase.getProductMovements(martillo.getId(),
                companyId.value().toString()));
        StockMovementResponse out = movements.stream().filter(m -> m.getType() == MovementType.OUT).findFirst()
                .orElseThrow();
        assertEquals(0, new BigDecimal("2").compareTo(out.getQuantity()));
        assertEquals("POS " + sale.get("id").asText(), out.getReferenceDocument());

        // 2. Boleta electrónica 39 emitida con folio del CAF, pagada (no queda por cobrar).
        Invoice boleta = transactionTemplate.execute(s -> invoiceRepository.findById(boletaId).orElseThrow());
        assertEquals(InvoiceType.BOLETA_ELECTRONICA, boleta.getType());
        assertEquals(1L, boleta.getFolio());
        assertEquals(Invoice.ORIGIN_DTE_EMISSION, boleta.getOrigin());
        assertEquals(PaymentStatus.PAID, boleta.getStatus());
        assertEquals(0, new BigDecimal("23800").compareTo(boleta.getTotalAmount()));
        assertEquals(0, new BigDecimal("20000").compareTo(boleta.getNetAmount()));
        assertEquals(0, new BigDecimal("3800").compareTo(boleta.getTaxAmount()));
        // B35: la boleta se paga en el mesón, vence el día de emisión y su fuente es CONTADO.
        assertEquals(boleta.getDate(), boleta.getDueDate());
        assertEquals(InvoiceDueDatePolicy.SOURCE_CASH, boleta.getDueDateSource());

        // 3. Asiento: caja contra ventas e IVA, costo de ventas contra mercaderías.
        AccountingEntry entry = transactionTemplate.execute(s -> accountingEntryRepository
                .findBySourceDocument(companyId, boletaId)).get(0);
        assertEquals(entryId, entry.getId());
        assertLine(entry, "110101", "23800", "0");   // Caja
        assertLine(entry, "210401", "0", "3800");    // IVA débito
        assertLine(entry, "410101", "0", "20000");   // Ventas
        assertLine(entry, "510101", "12000", "0");   // Costo de ventas (2 × 6.000)
        assertLine(entry, "110301", "0", "12000");   // Mercaderías
        assertEquals(LocalDate.now(), entry.getEntryDate());

        // Si el SII acepta la boleta después, no se contabiliza otra vez.
        assertEquals(DocumentAccountingService.Outcome.ALREADY_ACCOUNTED, transactionTemplate.execute(s ->
                documentAccountingService.account(boleta, DocumentAccountingService.Trigger.SII_ACCEPTED)));
        assertEquals(1, transactionTemplate.execute(s -> accountingEntryRepository
                .findBySourceDocument(companyId, boletaId)).size());
    }

    @Test
    void ventaSinStockOSinCafNoDejaNada() throws Exception {
        ProductResponse taladro = productWithStock("TAL-1", "Taladro", "50000", "1", "30000");

        // Sin CAF de boletas: 409 con el motivo y el stock no se movió.
        MvcResult noCaf = raw(post("/api/v1/pos/transactions"), salesToken, saleJson(taladro.getId(), 1, "CARD"));
        assertEquals(409, noCaf.getResponse().getStatus(), noCaf.getResponse().getContentAsString());
        assertStock(taladro.getId(), "1");

        uploadCaf(39, 1, 50);
        // Más unidades que el stock: 400 con el motivo, sin boleta ni asiento.
        MvcResult noStock = raw(post("/api/v1/pos/transactions"), salesToken, saleJson(taladro.getId(), 3, "CASH"));
        assertEquals(400, noStock.getResponse().getStatus());
        assertTrue(noStock.getResponse().getContentAsString(StandardCharsets.UTF_8).contains("Stock insuficiente"));
        assertStock(taladro.getId(), "1");
        assertEquals(0, countOwn(InvoiceType.BOLETA_ELECTRONICA));

        // El folio no se consumió: la siguiente venta válida usa el folio 1, con tarjeta va a Banco.
        JsonNode ok = call(post("/api/v1/pos/transactions"), salesToken, saleJson(taladro.getId(), 1, "CARD"), 200);
        assertEquals(1, ok.get("boletaFolio").asLong());
        AccountingEntry entry = transactionTemplate.execute(s -> accountingEntryRepository
                .findBySourceDocument(companyId, UUID.fromString(ok.get("boletaInvoiceId").asText()))).get(0);
        assertLine(entry, "110201", "50000", "0");
        assertStock(taladro.getId(), "0");

        // Producto inexistente: 422.
        MvcResult unknown = raw(post("/api/v1/pos/transactions"), salesToken, saleJson(999_999_999L, 1, "CASH"));
        assertEquals(422, unknown.getResponse().getStatus());
    }

    // ---------------------------------------------------------- Compras

    @Test
    void ordenRecibidaMueveStockYRegistraCuentaPorPagar() throws Exception {
        ProductResponse clavos = productWithStock("CLV-1", "Clavos 2\"", "1500", "10", "500");

        JsonNode po = call(post("/api/v1/procurement/orders"), adminToken, """
                {"supplierRut":"76543210-3","supplierName":"Proveedor Sur SA","expectedDeliveryDate":"%s",
                 "lines":[{"productId":"%d","description":"Clavos","quantity":30,"unitPrice":700},
                          {"productId":null,"description":"Flete","quantity":1,"unitPrice":5000}]}
                """.formatted(LocalDate.now().plusDays(3), clavos.getId()), 200);
        String id = po.get("id").asText();

        // Una orden en borrador no se recibe.
        assertEquals(409, raw(post("/api/v1/procurement/orders/" + id + "/received"), adminToken, null)
                .getResponse().getStatus());
        call(post("/api/v1/procurement/orders/" + id + "/sent"), adminToken, null, 200);
        JsonNode received = call(post("/api/v1/procurement/orders/" + id + "/received"), adminToken, null, 200);
        assertEquals("RECEIVED", received.get("status").asText());

        // Stock 10 → 40 y costo medio (10×500 + 30×700) / 40 = 650.
        ProductResponse after = inCompany(() -> inventoryUseCase.getProduct(clavos.getId(), companyId.value().toString()));
        assertEquals(0, new BigDecimal("40").compareTo(after.getCurrentStock()));
        assertEquals(0, new BigDecimal("650").compareTo(after.getAverageCost()));

        // Cuenta por pagar: Mercaderías 21.000 + Existencias por clasificar 5.000 / Facturas por recibir 26.000.
        AccountingEntry entry = transactionTemplate.execute(s -> accountingEntryRepository
                .findBySourceDocument(companyId, UUID.fromString(id))).get(0);
        assertEquals(UUID.fromString(received.get("accountingEntryId").asText()), entry.getId());
        assertLine(entry, "110301", "21000", "0");
        assertLine(entry, "110399", "5000", "0");
        assertLine(entry, "210110", "0", "26000");

        // Recibir otra vez no duplica stock ni deuda.
        assertEquals(409, raw(post("/api/v1/procurement/orders/" + id + "/received"), adminToken, null)
                .getResponse().getStatus());
        assertStock(clavos.getId(), "40");
    }

    // ---------------------------------------------------------- Tesorería

    @Test
    void proyeccionDeTesoreriaSaleDeDatosRealesOAvisaQueNoHay() throws Exception {
        JsonNode empty = call(get("/api/v1/treasury/ai-forecast?days=30"), treasurerToken, null, 200);
        assertFalse(empty.get("dataAvailable").asBoolean());
        assertFalse(empty.get("simulated").asBoolean());
        assertEquals(0, empty.get("dailyForecast").size());
        assertTrue(empty.get("message").asText().startsWith("No hay datos"));

        // Caja con 1.000.000 (aporte) y una venta por cobrar que vence en 10 días, con su
        // asiento (B34: la tesorería solo proyecta documentos contabilizados).
        call(post("/api/v1/treasury/cash-entries"), treasurerToken, """
                {"date":"%s","description":"Aporte de caja","amount":1000000,"category":"OTHER"}
                """.formatted(LocalDate.now()), 200);
        inCompany(() -> {
            transactionTemplate.executeWithoutResult(s -> {
                Invoice sale = invoiceRepository.save(new Invoice(UUID.randomUUID(),
                        companyId, InvoiceType.FACTURA_ELECTRONICA, 9001L, rut, "77888999-4", "Cliente Uno",
                        LocalDate.now(), LocalDate.now().plusDays(10), new BigDecimal("100000"),
                        new BigDecimal("19000"), new BigDecimal("119000"), BigDecimal.ZERO, BigDecimal.ZERO,
                        Invoice.ORIGIN_SII, com.casrusil.siierpai.modules.invoicing.domain.model.TransactionType.SALE,
                        PaymentStatus.PENDING, List.of(), "CLP"));
                documentAccountingService.account(sale, DocumentAccountingService.Trigger.REGISTERED);
            });
            return null;
        });

        JsonNode forecast = call(get("/api/v1/treasury/ai-forecast?days=30"), treasurerToken, null, 200);
        assertTrue(forecast.get("dataAvailable").asBoolean());
        assertEquals(0, new BigDecimal("1000000").compareTo(forecast.get("currentLiquidity").decimalValue()));
        assertEquals(0, new BigDecimal("1119000").compareTo(forecast.get("predictedLiquidity").decimalValue()));
        JsonNode day10 = forecast.get("dailyForecast").get(9);
        assertEquals(LocalDate.now().plusDays(10).toString(), day10.get("date").asText());
        assertEquals(0, new BigDecimal("119000").compareTo(day10.get("inflows").decimalValue()));
    }

    // ---------------------------------------------------------- Bancos

    @Test
    void conciliacionSoloConMovimientosRealesImportados() throws Exception {
        // Sin bancos conectados, sincronizar no inventa nada: 422.
        MvcResult sync = raw(post("/api/v1/banking/sync"), treasurerToken, null);
        assertEquals(422, sync.getResponse().getStatus());
        assertEquals(0, call(get("/api/v1/banking/transactions"), treasurerToken, null, 200).size());

        String csv = """
                Fecha;Descripción;Cargo;Abono;N° Operación
                01-12-2026;Transferencia Proveedor Sur SA;150.000;;A-1
                02-12-2026;Depósito cliente;;500.000;A-2
                03-12-2026;Comisión mantención;3.990;;
                """;
        JsonNode first = importCsv(csv);
        assertEquals(3, first.get("imported").asInt());
        JsonNode again = importCsv(csv);
        assertEquals(0, again.get("imported").asInt());
        assertEquals(3, again.get("duplicates").asInt());

        JsonNode list = call(get("/api/v1/banking/transactions"), treasurerToken, null, 200);
        assertEquals(3, list.size());
        boolean hasOutflow = false;
        for (JsonNode tx : list) {
            assertEquals("IMPORT", tx.get("source").asText());
            hasOutflow |= tx.get("amount").decimalValue().compareTo(new BigDecimal("-150000")) == 0;
        }
        assertTrue(hasOutflow, "El cargo debe quedar negativo");

        String txId = list.get(0).get("id").asText();
        call(get("/api/v1/banking/transactions/" + txId + "/matches"), treasurerToken, null, 200);
        assertEquals(200, raw(post("/api/v1/banking/transactions/" + txId + "/reconcile"), treasurerToken, null)
                .getResponse().getStatus());
        // Un asiento de otra empresa (o inexistente) no sirve para conciliar.
        assertEquals(404, raw(post("/api/v1/banking/transactions/" + txId + "/reconcile"), treasurerToken,
                "{\"accountingEntryId\":\"" + UUID.randomUUID() + "\"}").getResponse().getStatus());
    }

    // ---------------------------------------------------------- apoyo

    private JsonNode importCsv(String csv) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "cartola.csv", "text/csv",
                csv.getBytes(StandardCharsets.UTF_8));
        MvcResult result = mockMvc.perform(multipart("/api/v1/banking/transactions/import").file(file)
                .param("bankName", "Banco de Prueba").param("accountNumber", "000123456")
                .header("Authorization", "Bearer " + treasurerToken)).andReturn();
        assertEquals(200, result.getResponse().getStatus(), result.getResponse().getContentAsString());
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private ProductResponse productWithStock(String sku, String name, String salePrice, String stock, String cost) {
        return inCompany(() -> {
            String company = companyId.value().toString();
            ProductRequest request = new ProductRequest();
            request.setSku(sku);
            request.setName(name);
            request.setSalePrice(new BigDecimal(salePrice));
            ProductResponse product = inventoryUseCase.createProduct(request, company);
            transactionTemplate.executeWithoutResult(s -> inventoryUseCase.registerMovement(product.getId(),
                    StockMovementRequest.builder().type(MovementType.IN).quantity(new BigDecimal(stock))
                            .unitCost(new BigDecimal(cost)).build(), company));
            return product;
        });
    }

    private void assertStock(Long productId, String expected) {
        ProductResponse p = inCompany(() -> inventoryUseCase.getProduct(productId, companyId.value().toString()));
        assertEquals(0, new BigDecimal(expected).compareTo(p.getCurrentStock()), "stock");
    }

    private static void assertLine(AccountingEntry entry, String account, String debit, String credit) {
        AccountingEntryLine line = entry.getLines().stream().filter(l -> l.accountCode().equals(account)).findFirst()
                .orElseThrow(() -> new AssertionError("Falta la cuenta " + account + " en " + entry.getLines()));
        assertEquals(0, new BigDecimal(debit).compareTo(line.debit()), account + " debe");
        assertEquals(0, new BigDecimal(credit).compareTo(line.credit()), account + " haber");
    }

    private String saleJson(Long productId, int quantity, String method) {
        return """
                {"posTerminalId":"CAJA-1","cashierName":"Ana","paymentMethod":"%s",
                 "items":[{"productId":"%d","productName":"x","quantity":%d,"unitPrice":50000}]}
                """.formatted(method, productId, quantity);
    }

    private JsonNode call(MockHttpServletRequestBuilder request, String token, String body, int expected)
            throws Exception {
        MvcResult result = raw(request, token, body);
        String content = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertEquals(expected, result.getResponse().getStatus(), content);
        return content.isBlank() ? null : objectMapper.readTree(content);
    }

    private MvcResult raw(MockHttpServletRequestBuilder request, String token, String body) throws Exception {
        request.header("Authorization", "Bearer " + token);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mockMvc.perform(request).andReturn();
    }

    private void uploadCaf(int tipo, long desde, long hasta) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "caf.xml", "application/xml",
                SiiTestFixtures.officialCaf(cafKeys, rut, tipo, desde, hasta).getBytes(StandardCharsets.ISO_8859_1));
        MvcResult result = mockMvc.perform(multipart("/api/v1/sii/caf").file(file)
                .header("Authorization", "Bearer " + adminToken)).andReturn();
        assertEquals(200, result.getResponse().getStatus(), result.getResponse().getContentAsString());
    }

    private long countOwn(InvoiceType type) {
        return transactionTemplate.execute(s -> invoiceRepository.findByCompanyId(companyId).stream()
                .filter(i -> i.getType() == type).count());
    }

    private <T> T inCompany(Supplier<T> action) {
        Object[] out = new Object[1];
        CompanyContext.runInCompanyContext(companyId, () -> out[0] = action.get());
        @SuppressWarnings("unchecked")
        T value = (T) out[0];
        return value;
    }

    private CompanyId newCompany(String companyRut) {
        Company company = new Company(CompanyId.generate(), companyRut, "Ferretería B3 SpA",
                "b3-" + UUID.randomUUID() + "@example.com", true, java.time.Instant.now(), "Av. Prueba 300", null,
                "+56 2 2222 3333", null, true, "Venta de artículos de ferretería", "475201", "Santiago");
        CompanyId id = companyRepository.save(company).getId();
        assertNotNull(id);
        return id;
    }

    /** RUT aleatorio con dígito verificador válido. */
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
