package com.casrusil.siierpai.modules.integration_sii.application.service;

import com.casrusil.siierpai.modules.integration_sii.domain.exception.DteNotImplementedException;
import com.casrusil.siierpai.modules.integration_sii.domain.service.DteSenderService;
import com.casrusil.siierpai.modules.integration_sii.support.SiiTestFixtures;
import com.casrusil.siierpai.modules.invoicing.application.idempotency.IdempotencyKeyHolder;
import com.casrusil.siierpai.modules.invoicing.domain.model.Invoice;
import com.casrusil.siierpai.modules.invoicing.domain.model.InvoiceType;
import com.casrusil.siierpai.modules.invoicing.domain.port.in.CreateInvoiceUseCase;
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

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Emisión de DTE contra PostgreSQL real (Testcontainers): CAF con formato del
 * SII cargado por la API, emisión idempotente bajo concurrencia, nota de
 * crédito con referencia, XML y PDF descargables.
 */
@AutoConfigureMockMvc
class DteEmissionIntegrationTest extends BaseIntegrationTest {

    private static final int THREADS = 8;

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @Autowired private CompanyRepository companyRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private InvoiceRepository invoiceRepository;
    @Autowired private DteEmissionService emissionService;
    @Autowired private CreateInvoiceUseCase createInvoiceUseCase;
    @Autowired private DteSenderService senderService;
    @Autowired private org.springframework.transaction.support.TransactionTemplate transactionTemplate;

    private CompanyId companyId;
    private String rut;
    private String adminToken;
    private String salesToken;
    private KeyPair cafKeys;

    @BeforeEach
    void setUp() throws Exception {
        rut = randomRut();
        Company company = new Company(CompanyId.generate(), rut, "Ferretería de Prueba SpA",
                "a2-" + UUID.randomUUID() + "@example.com", true, java.time.Instant.now(), "Av. Prueba 100", null,
                "+56 2 2222 2222", null, true, "Venta de artículos de ferretería", "475201", "Santiago");
        companyId = companyRepository.save(company).getId();
        String hash = "$2a$10$AAAAAAAAAAAAAAAAAAAAAOhashDePruebaParaA2DteEmisionxxxxx";
        User admin = userRepository.save(User.create("admin-" + UUID.randomUUID() + "@example.com", "Admin", hash,
                UserRole.ADMIN, companyId));
        User sales = userRepository.save(User.create("ventas-" + UUID.randomUUID() + "@example.com", "Ventas", hash,
                UserRole.SALES, companyId));
        adminToken = jwtTokenProvider.generateToken(admin.getId(), companyId, UserRole.ADMIN);
        salesToken = jwtTokenProvider.generateToken(sales.getId(), companyId, UserRole.SALES);

        cafKeys = SiiTestFixtures.newRsaKeyPair();
        for (int tipo : new int[] { 33, 39, 61 }) {
            uploadCaf(SiiTestFixtures.officialCaf(cafKeys, rut, tipo, 1, 100), 200);
        }
    }

    @Test
    void cafConFormatoSiiSeCargaYLosErroresSon400() throws Exception {
        // Formato real del SII (issue #39): ya se cargó en setUp con 200.
        uploadCaf("esto no es xml", 400);
        uploadCaf(SiiTestFixtures.officialCaf(cafKeys, "11111111-1", 34, 1, 10), 400); // CAF de otro RUT
    }

    @Test
    void mismaClaveConcurrenteConsumeUnSoloFolio() throws Exception {
        String key = "doble-clic-" + UUID.randomUUID();
        String body = facturaJson("Cliente Uno Ltda.", "10000");

        List<MvcResult> results = concurrently(() -> mockMvc.perform(post("/api/v1/sii/dte/emit")
                .header("Authorization", "Bearer " + salesToken)
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)).andReturn());

        Set<String> invoiceIds = new HashSet<>();
        Set<Long> folios = new HashSet<>();
        int created = 0;
        for (MvcResult result : results) {
            int code = result.getResponse().getStatus();
            assertTrue(code == 201 || code == 200, "Respuesta inesperada " + code + ": "
                    + result.getResponse().getContentAsString());
            created += code == 201 ? 1 : 0;
            JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
            invoiceIds.add(json.get("invoiceId").asText());
            folios.add(json.get("folio").asLong());
        }
        assertEquals(1, created, "Solo la primera petición emite");
        assertEquals(1, invoiceIds.size());
        assertEquals(1, folios.size());
        assertEquals(1, countOwn(InvoiceType.FACTURA_ELECTRONICA), "Se consumió más de un folio");
    }

    @Test
    void mismaClaveConOtroContenidoEs422YNoEmite() throws Exception {
        String key = "reuso-" + UUID.randomUUID();
        emit(key, facturaJson("Cliente Uno Ltda.", "10000"), 201);
        emit(key, facturaJson("Cliente Uno Ltda.", "20000"), 422);
        emit("", facturaJson("Cliente Uno Ltda.", "20000"), 400); // sin clave
        assertEquals(1, countOwn(InvoiceType.FACTURA_ELECTRONICA));
    }

    @Test
    void postInvoicesConIdempotencyKeyConcurrenteConsumeUnSoloFolio() throws Exception {
        String key = "invoices-" + UUID.randomUUID();
        List<Invoice> invoices = concurrently(() -> {
            Invoice[] out = new Invoice[1];
            IdempotencyKeyHolder.set(key);
            try {
                CompanyContext.runInCompanyContext(companyId, () -> out[0] = createInvoiceUseCase.createInvoice(
                        Invoice.create(companyId, InvoiceType.FACTURA_ELECTRONICA, null, rut, "77888999-4",
                                LocalDate.now(), new BigDecimal("1000"), new BigDecimal("190"),
                                new BigDecimal("1190"), List.of())
                                .withReceiverName("Cliente")));
            } finally {
                IdempotencyKeyHolder.clear();
            }
            return out[0];
        });
        assertEquals(1, invoices.stream().map(Invoice::getId).distinct().count());
        assertEquals(Invoice.ORIGIN_DTE_EMISSION, invoices.get(0).getOrigin());
        assertEquals(1, countOwn(InvoiceType.FACTURA_ELECTRONICA));
    }

    @Test
    void notaDeCreditoReferenciaLaFacturaYEntregaXmlYPdf() throws Exception {
        JsonNode factura = emit("fac-" + UUID.randomUUID(), facturaJson("Cliente Uno Ltda.", "10000"), 201);
        long folio = factura.get("folio").asLong();
        assertEquals(11900, factura.get("montoTotal").asInt());

        String nc = """
                {"tipoDte":61,"receptor":{"rut":"77888999-4","razonSocial":"Cliente Uno Ltda."},
                 "lineas":[{"nombre":"Anula factura","cantidad":1,"precioUnitario":10000}],
                 "referencias":[{"tipoDocumento":"33","folio":"%d","fecha":"%s","codRef":1,"razon":"Anula factura"}]}
                """.formatted(folio, LocalDate.now());
        JsonNode notaCredito = emit("nc-" + UUID.randomUUID(), nc, 201);
        String id = notaCredito.get("invoiceId").asText();

        String xml = new String(mockMvc.perform(get("/api/v1/sii/dte/" + id + "/xml")
                .header("Authorization", "Bearer " + adminToken)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray(), StandardCharsets.ISO_8859_1);
        assertTrue(xml.contains("<TipoDTE>61</TipoDTE>"));
        assertTrue(xml.contains("<TpoDocRef>33</TpoDocRef><FolioRef>" + folio + "</FolioRef>"), xml);
        assertTrue(xml.contains("<CodRef>1</CodRef>"));
        assertTrue(xml.contains("<TED version=\"1.0\"><DD><RE>" + rut + "</RE><TD>61</TD>"));

        byte[] pdf = mockMvc.perform(get("/api/v1/sii/dte/" + id + "/pdf")
                .header("Authorization", "Bearer " + salesToken)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        assertTrue(new String(pdf, 0, 5, StandardCharsets.ISO_8859_1).startsWith("%PDF"), "No es un PDF");

        // Referencia a un folio que no existe: 422 y sin consumir folio de NC.
        String ncMala = nc.replace("\"folio\":\"" + folio + "\"", "\"folio\":\"99999\"");
        emit("nc-mala-" + UUID.randomUUID(), ncMala, 422);
        assertEquals(1, countOwn(InvoiceType.NOTA_CREDITO_ELECTRONICA));
    }

    @Test
    void boletaSeEmiteYSuEnvioResponde501() throws Exception {
        String boleta = """
                {"tipoDte":39,"lineas":[{"nombre":"Martillo","cantidad":1,"precioUnitario":11900}]}
                """;
        JsonNode emitida = emit("bol-" + UUID.randomUUID(), boleta, 201);
        assertEquals(10000, emitida.get("montoNeto").asInt());
        assertEquals(1900, emitida.get("montoIva").asInt());

        Invoice invoice = transactionTemplate.execute(status -> invoiceRepository
                .findById(UUID.fromString(emitida.get("invoiceId").asText())).orElseThrow());
        assertThrows(DteNotImplementedException.class, () -> senderService.sendInvoice(invoice, companyId));

        mockMvc.perform(post("/api/v1/sii/dte/" + invoice.getId() + "/send")
                .header("Authorization", "Bearer " + adminToken)).andExpect(status().isNotImplemented());
    }

    @Test
    void exportacionResponde501() throws Exception {
        emit("exp-" + UUID.randomUUID(), facturaJson("Cliente", "1000").replace("\"tipoDte\":33", "\"tipoDte\":110"),
                501);
    }

    private JsonNode emit(String key, String body, int expectedStatus) throws Exception {
        var request = post("/api/v1/sii/dte/emit")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
        if (!key.isEmpty()) {
            request.header("Idempotency-Key", key);
        }
        MvcResult result = mockMvc.perform(request).andReturn();
        assertEquals(expectedStatus, result.getResponse().getStatus(), result.getResponse().getContentAsString());
        String content = result.getResponse().getContentAsString();
        return content.isBlank() ? null : objectMapper.readTree(content);
    }

    private void uploadCaf(String xml, int expectedStatus) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "caf.xml", "application/xml",
                xml.getBytes(StandardCharsets.ISO_8859_1));
        MvcResult result = mockMvc.perform(multipart("/api/v1/sii/caf").file(file)
                .header("Authorization", "Bearer " + adminToken)).andReturn();
        assertEquals(expectedStatus, result.getResponse().getStatus(), result.getResponse().getContentAsString());
    }

    private String facturaJson(String receptor, String precio) {
        return """
                {"tipoDte":33,"receptor":{"rut":"77.888.999-4","razonSocial":"%s","giro":"Comercio"},
                 "lineas":[{"nombre":"Taladro","codigo":"TAL-1","cantidad":1,"precioUnitario":%s,"unidad":"UN"}]}
                """.formatted(receptor, precio);
    }

    private long countOwn(InvoiceType type) {
        return transactionTemplate.execute(status -> invoiceRepository.findByCompanyId(companyId).stream()
                .filter(i -> i.getType() == type).count());
    }

    private static <T> List<T> concurrently(Callable<T> task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<T>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < THREADS; i++) {
                futures.add(pool.submit(() -> {
                    start.await(10, TimeUnit.SECONDS);
                    return task.call();
                }));
            }
            start.countDown();
            List<T> out = new ArrayList<>();
            for (Future<T> f : futures) {
                T value = f.get(60, TimeUnit.SECONDS);
                assertNotNull(value);
                out.add(value);
            }
            return out;
        } finally {
            pool.shutdownNow();
        }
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
