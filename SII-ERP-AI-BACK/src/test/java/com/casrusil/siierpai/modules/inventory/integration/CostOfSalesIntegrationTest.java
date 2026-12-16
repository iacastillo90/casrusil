package com.casrusil.siierpai.modules.inventory.integration;

import com.casrusil.siierpai.modules.accounting.application.listener.InventoryCostOfSalesListener;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntry;
import com.casrusil.siierpai.modules.accounting.domain.model.AccountingEntryLine;
import com.casrusil.siierpai.modules.accounting.domain.port.out.AccountingEntryRepository;
import com.casrusil.siierpai.modules.sso.infrastructure.web.AuthController;
import com.casrusil.siierpai.shared.domain.valueobject.CompanyId;
import com.casrusil.siierpai.shared.test.BaseIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Una salida de bodega se valoriza al costo promedio ponderado y genera su asiento de costo de
 * ventas (Debe 510101 / Haber 110301), aunque la solicitud traiga otro costo.
 */
@AutoConfigureMockMvc
class CostOfSalesIntegrationTest extends BaseIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private AccountingEntryRepository accountingEntryRepository;

    private JsonNode json(org.springframework.test.web.servlet.ResultActions r) throws Exception {
        return objectMapper.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private String movement(String type, int quantity, int unitCost) {
        return "{\"type\":\"" + type + "\",\"quantity\":" + quantity + ",\"unitCost\":" + unitCost
                + ",\"movementDate\":\"2026-12-10T10:00:00\",\"referenceDocument\":\"GD-15\"}";
    }

    @Test
    void laSalidaDeBodegaGeneraElCostoDeVentasAlCostoPromedio() throws Exception {
        JsonNode admin = json(mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new AuthController.RegisterRequest("77000037-8",
                        "Empresa Bodega", "admin@bodega.cl", "Clave-segura-123", true))))
                .andExpect(status().isOk()));
        String token = "Bearer " + admin.get("token").asText();
        CompanyId companyId = new CompanyId(UUID.fromString(admin.get("companyId").asText()));

        JsonNode product = json(mockMvc.perform(post("/api/v1/inventory/products").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"sku\":\"HAR-25\",\"name\":\"Harina 25 kg\",\"salePrice\":5000,\"category\":\"Abarrotes\"}"))
                .andExpect(status().isCreated()));
        String movements = "/api/v1/inventory/products/" + product.get("id").asLong() + "/movements";

        // Dos compras: 10 a $1.000 y 10 a $1.200 dejan el costo promedio en $1.100.
        mockMvc.perform(post(movements).header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                .content(movement("IN", 10, 1000))).andExpect(status().isCreated());
        mockMvc.perform(post(movements).header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                .content(movement("IN", 10, 1200))).andExpect(status().isCreated());

        // La venta de 5 trae el precio de venta como costo: se ignora y se usa el promedio.
        JsonNode out = json(mockMvc.perform(post(movements).header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content(movement("OUT", 5, 5000)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.unitCost").value(1100.0)));
        String movementId = out.get("id").asText();

        List<AccountingEntry> entries = accountingEntryRepository.findByCompanyId(companyId).stream()
                .filter(e -> InventoryCostOfSalesListener.REFERENCE_TYPE.equals(e.getReferenceType()))
                .toList();
        assertThat(entries).hasSize(1);
        AccountingEntry entry = entries.get(0);
        assertThat(entry.getReferenceId()).isEqualTo(movementId);
        assertThat(entry.getEntryDate()).hasToString("2026-12-10");
        Map<String, AccountingEntryLine> lines = entry.getLines().stream()
                .collect(Collectors.toMap(AccountingEntryLine::accountCode, l -> l));
        assertThat(lines.get("510101").debit()).isEqualByComparingTo("5500");
        assertThat(lines.get("110301").credit()).isEqualByComparingTo("5500");

        // Sacar más de lo que hay es un conflicto, y no deja asiento.
        mockMvc.perform(post(movements).header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                .content(movement("OUT", 50, 0))).andExpect(status().isConflict());
        assertThat(accountingEntryRepository.findByCompanyId(companyId).stream()
                .filter(e -> InventoryCostOfSalesListener.REFERENCE_TYPE.equals(e.getReferenceType()))).hasSize(1);
    }
}
