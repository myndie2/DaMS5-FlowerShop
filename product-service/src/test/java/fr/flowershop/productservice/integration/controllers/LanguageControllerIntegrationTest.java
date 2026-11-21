package fr.flowershop.productservice.integration.controllers;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.support.PostgresTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.test.context.support.WithMockUser;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@WithMockUser(roles = "ADMIN")
@Tag("integration")
class LanguageControllerIntegrationTest extends PostgresTestSupport {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void returnsAvailableLanguagesOrderedByCode() throws Exception {
        mockMvc.perform(get("/languages"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))

                .andExpect(jsonPath("$[0].languageId").value("00000000-0000-4000-8000-000000000002"))
                .andExpect(jsonPath("$[0].code").value("en"))
                .andExpect(jsonPath("$[0].name").value("English"))

                .andExpect(jsonPath("$[1].languageId").value("00000000-0000-4000-8000-000000000003"))
                .andExpect(jsonPath("$[1].code").value("es"))
                .andExpect(jsonPath("$[1].name").value("Español"))

                .andExpect(jsonPath("$[2].languageId").value("00000000-0000-4000-8000-000000000001"))
                .andExpect(jsonPath("$[2].code").value("fr"))
                .andExpect(jsonPath("$[2].name").value("Français"))

                .andExpect(jsonPath("$[3].languageId").value("00000000-0000-4000-8000-000000000004"))
                .andExpect(jsonPath("$[3].code").value("it"))
                .andExpect(jsonPath("$[3].name").value("Italiano"));
    }
}