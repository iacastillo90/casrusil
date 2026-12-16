package com.casrusil.siierpai.modules.invoicing.integration;

import com.casrusil.siierpai.modules.sso.infrastructure.web.AuthController;
import com.casrusil.siierpai.shared.test.BaseIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Aceptar una cotización prepara un borrador de factura, que se revisa y nunca se emite solo. */
@AutoConfigureMockMvc
class InvoiceDraftIntegrationTest extends BaseIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    private String register(String rut, String email) throws Exception {
        String body = mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new AuthController.RegisterRequest(rut, "Empresa " + rut, email, "Clave-segura-123", true))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + objectMapper.readTree(body).get("token").asText();
    }

    @Test
    void aceptarUnaCotizacionCreaUnBorradorEditableUnaSolaVez() throws Exception {
        String token = register("77000034-3", "ventas@borrador.cl");
        String otra = register("77000035-1", "ventas@otra.cl");

        String quote = mockMvc.perform(post("/api/v1/crm/quotes").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"clientRut\":\"76086428-5\",\"clientName\":\"Cliente SpA\","
                                + "\"expirationDate\":\"2099-12-31\",\"lines\":[{\"description\":\"Asesoría\","
                                + "\"quantity\":2,\"unitPrice\":50000}]}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String quoteId = objectMapper.readTree(quote).get("id").asText();

        mockMvc.perform(post("/api/v1/crm/quotes/" + quoteId + "/accept").header("Authorization", token))
                .andExpect(status().isOk());

        JsonNode drafts = objectMapper.readTree(mockMvc.perform(get("/api/v1/invoice-drafts")
                        .header("Authorization", token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(drafts).hasSize(1);
        JsonNode draft = drafts.get(0);
        assertThat(draft.get("status").asText()).isEqualTo("DRAFT");
        assertThat(draft.get("sourceId").asText()).isEqualTo(quoteId);
        assertThat(draft.get("netAmount").decimalValue()).isEqualByComparingTo("100000");
        assertThat(draft.get("taxAmount").decimalValue()).isEqualByComparingTo("19000");
        assertThat(draft.get("totalAmount").decimalValue()).isEqualByComparingTo("119000");
        String draftId = draft.get("id").asText();

        // Otra empresa no lo ve.
        mockMvc.perform(get("/api/v1/invoice-drafts/" + draftId).header("Authorization", otra))
                .andExpect(status().isNotFound());

        // Se edita antes de emitir.
        mockMvc.perform(put("/api/v1/invoice-drafts/" + draftId).header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"receiverRut\":\"76086428-5\",\"receiverName\":\"Cliente SpA\","
                                + "\"lines\":[{\"description\":\"Asesoría\",\"quantity\":1,\"unitPrice\":80000}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalAmount").value(95200));

        // Descartado ya no se puede editar.
        mockMvc.perform(post("/api/v1/invoice-drafts/" + draftId + "/discard").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISCARDED"));
        mockMvc.perform(put("/api/v1/invoice-drafts/" + draftId).header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"receiverRut\":\"76086428-5\",\"receiverName\":\"X\","
                                + "\"lines\":[{\"description\":\"Y\",\"quantity\":1,\"unitPrice\":1}]}"))
                .andExpect(status().isConflict());
    }

    @Test
    void emitirDesdeElBorradorLoMarcaEmitidoYNoDejaEmitirloDosVeces() throws Exception {
        String token = register("77000038-6", "ventas@emitir.cl");

        String quote = mockMvc.perform(post("/api/v1/crm/quotes").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"clientRut\":\"76086428-5\",\"clientName\":\"Cliente SpA\","
                                + "\"expirationDate\":\"2099-12-31\",\"lines\":[{\"description\":\"Mantención\","
                                + "\"quantity\":1,\"unitPrice\":100000}]}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String quoteId = objectMapper.readTree(quote).get("id").asText();
        mockMvc.perform(post("/api/v1/crm/quotes/" + quoteId + "/accept").header("Authorization", token))
                .andExpect(status().isOk());
        String draftId = objectMapper.readTree(mockMvc.perform(get("/api/v1/invoice-drafts")
                        .header("Authorization", token))
                .andReturn().getResponse().getContentAsString()).get(0).get("id").asText();

        String invoiceJson = "{\"tipoDte\":33,\"folio\":501,\"rutEmisor\":\"77000038-6\","
                + "\"rutReceptor\":\"76086428-5\",\"razonSocialEmisor\":\"Empresa 77000038-6\","
                + "\"fechaEmision\":\"2026-12-15\",\"montoNeto\":100000,\"montoIva\":19000,"
                + "\"montoTotal\":119000,\"lines\":[{\"description\":\"Mantención\",\"quantity\":1,"
                + "\"unitPrice\":100000,\"totalAmount\":100000}],\"draftId\":\"" + draftId + "\"}";
        // Sin folio y sin CAF cargado no se emite, y el borrador sigue pendiente.
        mockMvc.perform(post("/api/v1/invoices").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invoiceJson.replace("\"folio\":501,", "")))
                .andExpect(status().isConflict());
        mockMvc.perform(get("/api/v1/invoice-drafts/" + draftId).header("Authorization", token))
                .andExpect(jsonPath("$.status").value("DRAFT"));

        String invoice = mockMvc.perform(post("/api/v1/invoices").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content(invoiceJson))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String invoiceId = objectMapper.readTree(invoice).get("id").asText();

        mockMvc.perform(get("/api/v1/invoice-drafts/" + draftId).header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ISSUED"))
                .andExpect(jsonPath("$.issuedInvoiceId").value(invoiceId));

        // El mismo borrador no se factura dos veces, y la segunda factura no queda guardada.
        mockMvc.perform(post("/api/v1/invoices").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content(invoiceJson.replace("501", "502")))
                .andExpect(status().isConflict());
        JsonNode invoices = objectMapper.readTree(mockMvc.perform(get("/api/v1/invoices")
                        .header("Authorization", token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(invoices).hasSize(1);
    }
}
