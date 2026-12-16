package com.casrusil.siierpai.modules.sso;

import com.casrusil.siierpai.modules.sso.infrastructure.web.AuthController;
import com.casrusil.siierpai.modules.sso.infrastructure.web.CompanyController;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.boot.test.mock.mockito.MockBean;

import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@org.springframework.test.context.TestPropertySource(properties = "spring.main.allow-bean-definition-overriding=true")
public class SsoIntegrationTest extends com.casrusil.siierpai.shared.test.BaseIntegrationTest {

        @Autowired
        private MockMvc mockMvc;

        @Autowired
        private ObjectMapper objectMapper;

        @MockBean
        private com.casrusil.siierpai.modules.invoicing.infrastructure.adapter.in.rest.InvoiceController invoiceController;

        @MockBean
        private com.casrusil.siierpai.modules.accounting.infrastructure.adapter.in.rest.AccountingController accountingController;

        @MockBean
        private com.casrusil.siierpai.modules.ai_assistant.infrastructure.adapter.in.rest.AiAssistantController aiAssistantController;

        @MockBean
        private com.casrusil.siierpai.modules.integration_sii.infrastructure.adapter.in.rest.SiiIntegrationController siiIntegrationController;

        @MockBean
        private com.casrusil.siierpai.modules.integration_sii.infrastructure.adapter.out.soap.SiiAuthSoapClient siiAuthSoapClient;

        @MockBean
        private com.casrusil.siierpai.modules.integration_sii.infrastructure.adapter.out.soap.SiiRcvSoapClient siiRcvSoapClient;

        @Test
        void testRegisterAndLoginFlow() throws Exception {
                // 1. Register Company + Admin
                AuthController.RegisterRequest registerRequest = new AuthController.RegisterRequest(
                                "76123456-0",
                                "Test Company SpA",
                                "admin@test.com",
                                "password123", true);

                MvcResult registerResult = mockMvc.perform(post("/api/v1/auth/register")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(registerRequest)))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.token").exists())
                                .andReturn();

                String token = objectMapper.readValue(registerResult.getResponse().getContentAsString(), Map.class)
                                .get("token")
                                .toString();

                // 2. Login (Verify credentials)
                AuthController.LoginRequest loginRequest = new AuthController.LoginRequest(
                                "admin@test.com",
                                "password123");

                mockMvc.perform(post("/api/v1/auth/login")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(loginRequest)))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.token").exists());

                // 3. Access Protected Endpoint (Update Profile)
                CompanyController.UpdateCompanyRequest updateRequest = new CompanyController.UpdateCompanyRequest(
                                "Updated Company SpA",
                                "contact@updated.com",
                                null,
                                null,
                                null,
                                null,
                                null);

                mockMvc.perform(put("/api/v1/company/profile")
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(updateRequest)))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.razonSocial").value("Updated Company SpA"))
                                .andExpect(jsonPath("$.email").value("contact@updated.com"));
        }
}
