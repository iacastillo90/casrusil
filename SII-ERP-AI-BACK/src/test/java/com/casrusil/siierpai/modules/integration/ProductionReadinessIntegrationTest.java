package com.casrusil.siierpai.modules.integration;

import com.casrusil.siierpai.modules.sso.infrastructure.web.AuthController;
import com.casrusil.siierpai.shared.test.BaseIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Las rutas que el front llama existen y responden como el front espera: trazabilidad de facturas,
 * usuarios, preferencias, estado del SII, balance con sus cuentas, libro diario, F29, depreciación
 * de activos fijos, POS y Excel de inventario. La última prueba es un contrato: ningún GET que usa
 * el front debe responder 404 por ruta inexistente ni 500.
 */
@AutoConfigureMockMvc
class ProductionReadinessIntegrationTest extends BaseIntegrationTest {

    private static final ZoneId SANTIAGO = ZoneId.of("America/Santiago");

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    private JsonNode register(String rut, String email) throws Exception {
        String body = mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new AuthController.RegisterRequest(rut,
                        "Empresa " + rut, email, "Clave-segura-123", true))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body);
    }

    private JsonNode json(ResultActions r) throws Exception {
        return objectMapper.readTree(r.andReturn().getResponse().getContentAsString());
    }

    @Test
    void rutasDeFacturaUsuariosPreferenciasYSii() throws Exception {
        JsonNode admin = register("77000040-8", "admin@produccion.cl");
        String token = "Bearer " + admin.get("token").asText();
        String randomId = UUID.randomUUID().toString();

        mockMvc.perform(get("/api/v1/invoices/" + randomId).header("Authorization", token))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/invoices/" + randomId + "/audit-trail").header("Authorization", token))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/accounting/entries/by-invoice/" + randomId).header("Authorization", token))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/dashboard/finance/recent-activity").header("Authorization", token))
                .andExpect(status().isOk());

        // Preferencias: se guardan y se rechaza un valor que no es true/false.
        mockMvc.perform(put("/api/v1/notifications/preferences").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"false\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/notifications/preferences").header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.email").value("false"));
        mockMvc.perform(put("/api/v1/notifications/preferences").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"quizas\"}"))
                .andExpect(status().isBadRequest());

        // Nadie puede desactivarse a sí mismo; un usuario de otra empresa no existe.
        mockMvc.perform(delete("/api/v1/sso/users/" + admin.get("userId").asText()).header("Authorization", token))
                .andExpect(status().isBadRequest());
        mockMvc.perform(delete("/api/v1/sso/users/" + randomId).header("Authorization", token))
                .andExpect(status().isNotFound());

        // Sin folios el CAF queda pendiente; la empresa sin verificar no puede sincronizar.
        // (El perfil de test habilita el certificado compartido, así que el módulo sii no se afirma aquí.)
        mockMvc.perform(get("/api/v1/sii/status").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.modules.caf").value("PENDING"))
                .andExpect(jsonPath("$.details.caf").exists());
        mockMvc.perform(post("/api/v1/sii/sync").header("Authorization", token))
                .andExpect(status().isConflict());
    }

    @Test
    void regimenTributarioYTasaDePpmSeGuardanYAlimentanElF29() throws Exception {
        JsonNode admin = register("77000043-2", "admin@regimen.cl");
        String token = "Bearer " + admin.get("token").asText();

        // Sin configurar: Pro Pyme General con la tasa legal del mes (Circular SII 53/2025).
        mockMvc.perform(get("/api/v1/accounting/tax-settings").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.regime").value("PRO_PYME_GENERAL"))
                .andExpect(jsonPath("$.configured").value(false))
                .andExpect(jsonPath("$.legalPpmRate").value(true))
                .andExpect(jsonPath("$.monetaryCorrectionApplicable").value(false))
                .andExpect(jsonPath("$.currentPpmRate").exists());

        mockMvc.perform(put("/api/v1/accounting/tax-settings").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"regime\":\"OTRO\",\"ppmRate\":0.25}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/v1/accounting/tax-settings").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"regime\":\"PRO_PYME_GENERAL\",\"ppmRate\":12}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put("/api/v1/accounting/tax-settings").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"regime\":\"PRO_PYME_GENERAL\",\"ppmRate\":0.5}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ppmRate").value(0.5))
                .andExpect(jsonPath("$.legalPpmRate").value(false));
        mockMvc.perform(get("/api/v1/accounting/f29").header("Authorization", token)
                .param("period", YearMonth.now(SANTIAGO).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ppmRate").value(0.5));

        // Tasa vacía: vuelve a la legal y queda guardada como configurada.
        mockMvc.perform(put("/api/v1/accounting/tax-settings").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"regime\":\"PRO_PYME_GENERAL\",\"ppmRate\":null}"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/accounting/tax-settings").header("Authorization", token))
                .andExpect(jsonPath("$.configured").value(true))
                .andExpect(jsonPath("$.legalPpmRate").value(true))
                .andExpect(jsonPath("$.ppmRate").doesNotExist());

        // El borrador del F22 usa el mismo régimen; antes fallaba con 500 si la empresa no tenía perfil.
        mockMvc.perform(post("/api/v1/annual-close/f22/calculate/" + YearMonth.now(SANTIAGO).getYear())
                .header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.calculatedTax").value(0));
        mockMvc.perform(get("/api/v1/accounting/trial-balance").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balanced").value(true));
        mockMvc.perform(get("/api/v1/accounting/trial-balance").param("from", "2026-12-31").param("to", "2026-01-01")
                .header("Authorization", token))
                .andExpect(status().isBadRequest());
    }

    @Test
    void depreciacionLibroDiarioBalanceF29PosEInventario() throws Exception {
        JsonNode admin = register("77000041-6", "admin@activos.cl");
        String token = "Bearer " + admin.get("token").asText();
        YearMonth now = YearMonth.now(SANTIAGO);
        LocalDate purchase = now.minusMonths(3).atDay(1);

        // Notebook de $721 a 72 meses: $10 al mes, desde el mes siguiente a la compra.
        mockMvc.perform(post("/api/v1/fixed-assets").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Notebook\",\"category\":\"IT\",\"purchaseValue\":721,\"purchaseDate\":\""
                        + purchase + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usefulLifeMonths").value(72))
                .andExpect(jsonPath("$.monthlyDepreciation").value(10));
        mockMvc.perform(post("/api/v1/fixed-assets").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Futuro\",\"category\":\"IT\",\"purchaseValue\":721,\"purchaseDate\":\""
                        + now.plusMonths(2).atDay(1) + "\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/fixed-assets/useful-life-table").header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.VEHICLE").value(84));

        mockMvc.perform(post("/api/v1/fixed-assets/run-depreciation").param("period", "abc")
                .header("Authorization", token)).andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/fixed-assets/run-depreciation").param("period", now.plusMonths(1).toString())
                .header("Authorization", token)).andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/fixed-assets/run-depreciation").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.period").value(now.toString()))
                .andExpect(jsonPath("$.totalAmount").value(30))
                .andExpect(jsonPath("$.entryCreated").value(true));
        // El mismo mes no se deprecia dos veces.
        mockMvc.perform(post("/api/v1/fixed-assets/run-depreciation").header("Authorization", token))
                .andExpect(status().isConflict());
        mockMvc.perform(get("/api/v1/fixed-assets").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].accumulatedDepreciation").value(30))
                .andExpect(jsonPath("$[0].lastDepreciationPeriod").value(now.toString()));

        // Libro diario del mes: trae el asiento de depreciación; fechas al revés son un 400.
        JsonNode entries = json(mockMvc.perform(get("/api/v1/accounting/entries").header("Authorization", token)
                .param("from", now.atDay(1).toString()).param("to", now.atEndOfMonth().toString()))
                .andExpect(status().isOk()));
        assertThat(entries.toString()).contains("520501").contains("120901");
        mockMvc.perform(get("/api/v1/accounting/entries").header("Authorization", token)
                .param("from", "2026-12-31").param("to", "2026-01-01"))
                .andExpect(status().isBadRequest());

        // El balance trae las cuentas con su código, incluida la depreciación acumulada.
        JsonNode balance = json(mockMvc.perform(get("/api/v1/accounting/balance-sheet").header("Authorization", token)
                .param("date", now.atEndOfMonth().toString())).andExpect(status().isOk()));
        List<String> codes = new ArrayList<>();
        balance.get("lines").forEach(l -> codes.add(l.get("code").asText()));
        assertThat(codes).contains("120901");
        mockMvc.perform(get("/api/v1/accounting/balance-sheet").header("Authorization", token).param("date", "ayer"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/v1/accounting/f29").header("Authorization", token)
                .param("period", now.minusMonths(1).toString())).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/accounting/f29").header("Authorization", token).param("period", "noviembre"))
                .andExpect(status().isBadRequest());

        // POS: búsqueda por SKU de un producto real del inventario.
        mockMvc.perform(post("/api/v1/inventory/products").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"sku\":\"CAF-001\",\"name\":\"Café en grano\",\"salePrice\":5990}"))
                .andExpect(status().is2xxSuccessful());
        mockMvc.perform(get("/api/v1/pos/products/search").param("query", "CAF-001").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productName").value("Café en grano"))
                .andExpect(jsonPath("$.unitPrice").value(5990))
                .andExpect(jsonPath("$.quantity").value(1));
        mockMvc.perform(get("/api/v1/pos/products/search").param("query", "NO-EXISTE").header("Authorization", token))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/pos/products/search").param("query", " ").header("Authorization", token))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/v1/inventory/export/excel").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition",
                        org.hamcrest.Matchers.containsString("inventario-valorizado.xlsx")));
    }

    /**
     * Contrato front-back: los GET que el front usa (sin variables de ruta) existen y no fallan con
     * 500 para una empresa recién creada. Un 404 del dominio (por ejemplo, un período de
     * remuneraciones sin abrir) es válido; un 404 porque la ruta no existe, no.
     */
    @Test
    void contratoLosGetQueUsaElFrontNoFallan() throws Exception {
        JsonNode admin = register("77000042-4", "admin@contrato.cl");
        String token = "Bearer " + admin.get("token").asText();
        YearMonth prev = YearMonth.now(SANTIAGO).minusMonths(1);
        String from = prev.atDay(1).toString();
        String to = prev.atEndOfMonth().toString();

        List<String> paths = List.of(
                "/api/v1/accounting/entries?from=" + from + "&to=" + to,
                "/api/v1/accounting/f29?period=" + prev,
                "/api/v1/accounting/balance-sheet?date=" + to,
                "/api/v1/accounting/ledger/partners",
                "/api/v1/accounting/tax-settings",
                "/api/v1/accounting/trial-balance?from=" + prev.withMonth(1).atDay(1) + "&to=" + to,
                "/api/v1/b2b/catalog",
                "/api/v1/banking/connections",
                "/api/v1/banking/transactions",
                "/api/v1/company/profile",
                "/api/v1/compliance/dashboard",
                "/api/v1/crm/leads",
                "/api/v1/crm/quotes",
                "/api/v1/dashboard/finance/metrics",
                "/api/v1/dashboard/finance/recent-activity",
                "/api/v1/dms",
                "/api/v1/fees",
                "/api/v1/financial-shield/health",
                "/api/v1/fixed-assets",
                "/api/v1/fixed-assets/useful-life-table",
                "/api/v1/fleet/metrics",
                "/api/v1/inventory/export/excel",
                "/api/v1/inventory/products",
                "/api/v1/invoice-drafts",
                "/api/v1/invoices",
                "/api/v1/mrp/bom",
                "/api/v1/notifications/preferences",
                "/api/v1/payroll/employees",
                "/api/v1/payroll/linkable-users",
                "/api/v1/payroll/payslips?year=" + prev.getYear() + "&month=" + prev.getMonthValue(),
                "/api/v1/pos/transactions",
                "/api/v1/procurement/orders",
                "/api/v1/projects",
                "/api/v1/reports/income-statement?from=" + from + "&to=" + to,
                "/api/v1/reports/sales/excel",
                "/api/v1/sii/status",
                "/api/v1/sustainability/esg-report",
                "/api/v1/sustainability/score",
                "/api/v1/wms/locations");

        List<String> failures = new ArrayList<>();
        for (String path : paths) {
            var response = mockMvc.perform(get(path).header("Authorization", token)).andReturn().getResponse();
            int code = response.getStatus();
            boolean missingRoute = (code == 404 || code == 405)
                    && !response.getContentAsString().contains("\"errorCode\":\"NOT_FOUND\"");
            if (code >= 500 || missingRoute) {
                failures.add(path + " -> " + code);
            }
        }
        assertThat(failures).as("GET del front que fallan").isEmpty();
    }
}
