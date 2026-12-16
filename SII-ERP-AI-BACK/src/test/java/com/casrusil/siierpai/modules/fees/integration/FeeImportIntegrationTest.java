package com.casrusil.siierpai.modules.fees.integration;

import com.casrusil.siierpai.modules.sso.infrastructure.web.AuthController;
import com.casrusil.siierpai.shared.test.BaseIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** La importación de boletas de honorarios guarda, no duplica al repetir y se ve en el listado. */
@AutoConfigureMockMvc
class FeeImportIntegrationTest extends BaseIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    private static final String CSV = "N° Boleta;Estado;Fecha Boleta;Rut Emisor;Razón Social;Monto Bruto;Retencion;Monto Liquido\n"
            + "301;VIGENTE;10/02/2026;12345678-5;Prestador Uno;100000;15250;84750\n"
            + "302;VIGENTE;11/02/2026;11111111-1;Prestador Dos;200000;30500;169500\n"
            + "303;VIGENTE;;11111111-1;Prestador Dos;200000;30500;169500\n";

    private MockMultipartFile file(String content) {
        return new MockMultipartFile("file", "honorarios.csv", "text/csv",
                content.getBytes(StandardCharsets.ISO_8859_1));
    }

    @Test
    void importaListaYNoDuplicaAlVolverASubirElArchivo() throws Exception {
        JsonNode admin = objectMapper.readTree(mockMvc.perform(post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new AuthController.RegisterRequest("77000039-4",
                        "Empresa Honorarios", "admin@honorarios.cl", "Clave-segura-123", true))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        String token = "Bearer " + admin.get("token").asText();

        mockMvc.perform(multipart("/api/v1/fees/import").file(file(CSV)).header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.successCount").value(2))
                .andExpect(jsonPath("$.errorCount").value(1))
                .andExpect(jsonPath("$.duplicateCount").value(0))
                .andExpect(jsonPath("$.details[0]").value(org.hamcrest.Matchers.containsString("Línea 4")));

        // El mismo archivo otra vez no crea boletas nuevas.
        mockMvc.perform(multipart("/api/v1/fees/import").file(file(CSV)).header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.successCount").value(0))
                .andExpect(jsonPath("$.duplicateCount").value(2));

        mockMvc.perform(get("/api/v1/fees").param("year", "2026").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].folio").value(302))
                .andExpect(jsonPath("$[0].issuerName").value("Prestador Dos"))
                .andExpect(jsonPath("$[0].retentionAmount").value(30500.0));

        mockMvc.perform(get("/api/v1/fees").param("year", "2025").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        // Un archivo que no es el registro de honorarios se rechaza con un mensaje claro.
        mockMvc.perform(multipart("/api/v1/fees/import").file(file("Tipo Doc;Folio\n33;1\n"))
                .header("Authorization", token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("honorarios")));
    }
}
