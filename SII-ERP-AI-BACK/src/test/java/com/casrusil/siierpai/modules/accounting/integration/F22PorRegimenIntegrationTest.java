package com.casrusil.siierpai.modules.accounting.integration;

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
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** F22: 422 claro sin perfil; con perfil, tasa y advertencias según el régimen. */
@AutoConfigureMockMvc
@Transactional
class F22PorRegimenIntegrationTest extends BaseIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @Autowired private CompanyRepository companyRepository;
    @Autowired private UserRepository userRepository;

    private String token;

    @BeforeEach
    void seed() {
        String stamp = UUID.randomUUID().toString().substring(0, 8);
        CompanyId company = companyRepository.save(Company.create("76333333-" + stamp.charAt(0), "F22 " + stamp,
                "f22-" + stamp + "@example.com")).getId();
        User admin = userRepository.save(User.create("f22-" + stamp + "@example.com", "Admin", "x", UserRole.ADMIN,
                company));
        token = jwtTokenProvider.generateToken(admin.getId(), company, UserRole.ADMIN);
    }

    @Test
    void sinPerfilTributario_422() throws Exception {
        mockMvc.perform(post("/api/v1/annual-close/f22/calculate/{y}", 2025).header("Authorization", "Bearer " + token))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void porRegimen_tasaYAdvertencias() throws Exception {
        JsonNode general = f22("REGIME_14A_SEMI_INTEGRADO", 2025);
        assertThat(general.get("idpcRate").decimalValue()).isEqualByComparingTo("0.27");
        assertThat(general.get("monetaryCorrectionApplies").asBoolean()).isTrue();

        JsonNode proPyme = f22("REGIME_14D3_PROPYME_GENERAL", 2025);
        assertThat(proPyme.get("idpcRate").decimalValue()).isEqualByComparingTo("0.125");
        assertThat(proPyme.get("monetaryCorrectionApplies").asBoolean()).isFalse();
        assertThat(proPyme.get("warnings").toString()).contains("percibidos");

        JsonNode transparente = f22("REGIME_14D8_PROPYME_TRANSPARENTE", 2025);
        assertThat(transparente.get("idpcRate").decimalValue()).isEqualByComparingTo("0");
        assertThat(transparente.get("calculatedTax").decimalValue()).isEqualByComparingTo("0");

        saveProfile("REGIME_RENTA_PRESUNTA");
        mockMvc.perform(post("/api/v1/annual-close/f22/calculate/{y}", 2025).header("Authorization", "Bearer " + token))
                .andExpect(status().isUnprocessableEntity());
    }

    private JsonNode f22(String regime, int year) throws Exception {
        saveProfile(regime);
        String json = mockMvc.perform(post("/api/v1/annual-close/f22/calculate/{y}", year)
                .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(json);
    }

    private void saveProfile(String regime) throws Exception {
        mockMvc.perform(put("/api/v1/annual-close/tax-profile").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"regime\":\"" + regime + "\",\"ppmRate\":0.0025}"))
                .andExpect(status().isOk());
    }
}
