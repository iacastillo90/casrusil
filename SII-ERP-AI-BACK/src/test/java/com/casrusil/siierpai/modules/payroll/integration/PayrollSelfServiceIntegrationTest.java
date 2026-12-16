package com.casrusil.siierpai.modules.payroll.integration;

import com.casrusil.siierpai.modules.sso.domain.model.UserInvitation;
import com.casrusil.siierpai.modules.sso.domain.port.out.UserInvitationRepository;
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

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Autoservicio de liquidaciones: el trabajador vinculado ve solo las suyas, y solo de períodos
 * cerrados. Al cerrar, el impuesto único retenido aparece en el F29 (código 48).
 */
@AutoConfigureMockMvc
class PayrollSelfServiceIntegrationTest extends BaseIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private UserInvitationRepository invitationRepository;

    private JsonNode json(String body) throws Exception {
        return objectMapper.readTree(body);
    }

    private String body(org.springframework.test.web.servlet.ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    @Test
    void elTrabajadorVinculadoVeSoloSusLiquidacionesCerradasYElF29LlevaElCodigo48() throws Exception {
        JsonNode admin = json(body(mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new AuthController.RegisterRequest("77000036-K",
                        "Empresa Nomina", "admin@nomina.cl", "Clave-segura-123", true))))
                .andExpect(status().isOk())));
        String adminToken = "Bearer " + admin.get("token").asText();
        CompanyId companyId = new CompanyId(UUID.fromString(admin.get("companyId").asText()));

        // Un trabajador con usuario propio (rol básico).
        UserInvitation inv = invitationRepository.save(UserInvitation.create("trabajador@nomina.cl", companyId, "USER"));
        mockMvc.perform(post("/api/v1/auth/invitations/accept").contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"" + inv.getToken() + "\",\"fullName\":\"Ana Pérez\",\"password\":\"Clave-segura-456\"}"))
                .andExpect(status().isOk());
        JsonNode worker = json(body(mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"trabajador@nomina.cl\",\"password\":\"Clave-segura-456\"}"))
                .andExpect(status().isOk())));
        String workerToken = "Bearer " + worker.get("token").asText();
        String workerUserId = worker.get("userId").asText();

        // Sin vínculo no hay liquidaciones que ver.
        mockMvc.perform(get("/api/v1/payroll/me/payslips").header("Authorization", workerToken))
                .andExpect(status().isNotFound());

        JsonNode employee = json(body(mockMvc.perform(post("/api/v1/payroll/employees").header("Authorization", adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"rut\":\"15000001-7\",\"fullName\":\"Ana Pérez\",\"baseSalary\":1500000,"
                        + "\"afp\":\"Habitat\",\"healthSystem\":\"FONASA\",\"familyLoads\":0,"
                        + "\"contractType\":\"INDEFINIDO\"}"))
                .andExpect(status().isOk())));
        long employeeId = employee.get("id").asLong();

        // RR.HH. ve los usuarios que puede vincular (sin datos sensibles); el trabajador no.
        mockMvc.perform(get("/api/v1/payroll/linkable-users").header("Authorization", adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.email == 'trabajador@nomina.cl')].id").value(workerUserId))
                .andExpect(jsonPath("$[0].passwordHash").doesNotExist());
        mockMvc.perform(get("/api/v1/payroll/linkable-users").header("Authorization", workerToken))
                .andExpect(status().isForbidden());

        // El trabajador no puede vincularse solo, y un usuario de otra empresa no sirve.
        mockMvc.perform(put("/api/v1/payroll/employees/" + employeeId + "/user").header("Authorization", workerToken)
                .contentType(MediaType.APPLICATION_JSON).content("{\"userId\":\"" + workerUserId + "\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/v1/payroll/employees/" + employeeId + "/user").header("Authorization", adminToken)
                .contentType(MediaType.APPLICATION_JSON).content("{\"userId\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(put("/api/v1/payroll/employees/" + employeeId + "/user").header("Authorization", adminToken)
                .contentType(MediaType.APPLICATION_JSON).content("{\"userId\":\"" + workerUserId + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(workerUserId));

        mockMvc.perform(post("/api/v1/payroll/periods").header("Authorization", adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"year\":2026,\"month\":11,\"ufValue\":39500,\"utmValue\":69000,\"minimumWage\":529000}"))
                .andExpect(status().isOk());
        String periodBody = "{\"year\":2026,\"month\":11}";
        JsonNode payslips = json(body(mockMvc.perform(post("/api/v1/payroll/calculate").header("Authorization", adminToken)
                .contentType(MediaType.APPLICATION_JSON).content(periodBody))
                .andExpect(status().isOk())));
        long payslipId = payslips.get(0).get("id").asLong();

        // Mientras el período esté abierto la liquidación no es definitiva: no se muestra.
        mockMvc.perform(get("/api/v1/payroll/me/payslips").header("Authorization", workerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        mockMvc.perform(post("/api/v1/payroll/periods/close").header("Authorization", adminToken)
                .contentType(MediaType.APPLICATION_JSON).content(periodBody))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/payroll/me/payslips").header("Authorization", workerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(payslipId));
        mockMvc.perform(get("/api/v1/payroll/me/payslips/" + payslipId + "/pdf").header("Authorization", workerToken))
                .andExpect(status().isOk());
        // El trabajador no entra a la nómina de la empresa.
        mockMvc.perform(get("/api/v1/payroll/employees").header("Authorization", workerToken))
                .andExpect(status().isForbidden());

        // El impuesto único de la liquidación queda en el F29 de noviembre (código 48).
        JsonNode f29 = json(body(mockMvc.perform(get("/api/v1/accounting/f29").param("period", "2026-11")
                .header("Authorization", adminToken)).andExpect(status().isOk())));
        java.math.BigDecimal singleTax = payslips.get(0).get("singleTax").decimalValue();
        assertThat(singleTax.signum()).isPositive();
        assertThat(f29.get("payrollTaxWithholding").decimalValue()).isEqualByComparingTo(singleTax);
        boolean hasCode48 = false;
        for (JsonNode line : f29.get("details")) {
            if ("48".equals(line.get("code").asText())) {
                hasCode48 = line.get("amount").decimalValue().compareTo(singleTax) == 0;
            }
        }
        assertThat(hasCode48).isTrue();
    }
}
