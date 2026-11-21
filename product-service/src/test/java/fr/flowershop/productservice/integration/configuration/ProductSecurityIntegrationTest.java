package fr.flowershop.productservice.integration.configuration;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.configuration.SecurityConfig;
import fr.flowershop.productservice.controllers.LanguageController;
import fr.flowershop.productservice.controllers.VatController;
import fr.flowershop.productservice.dto.VatRequest;
import fr.flowershop.productservice.models.Vat;
import fr.flowershop.productservice.services.LanguageService;
import fr.flowershop.productservice.services.VatService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {
        LanguageController.class,
        VatController.class
})
@Import(SecurityConfig.class)
@Tag("integration")
class ProductSecurityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private LanguageService languageService;

    @MockitoBean
    private VatService vatService;

    // Évite un accès réseau à Keycloak dans ces tests d'autorisations.
    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void allowsPublicLanguageConsultation() throws Exception {
        when(languageService.findAll()).thenReturn(List.of());

        mockMvc.perform(get("/languages"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void refusesAnonymousVatConsultation() throws Exception {
        mockMvc.perform(get("/vats"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void refusesUserVatConsultation() throws Exception {
        mockMvc.perform(get("/vats")
                        .with(jwt().authorities(
                                new SimpleGrantedAuthority("ROLE_USER")
                        )))
                .andExpect(status().isForbidden());
    }

    @Test
    void allowsAdminVatConsultation() throws Exception {
        when(vatService.findAll()).thenReturn(List.of());

        mockMvc.perform(get("/vats")
                        .with(jwt().authorities(
                                new SimpleGrantedAuthority("ROLE_ADMIN")
                        )))
                .andExpect(status().isOk());
    }

    @Test
    void refusesAnonymousVatCreation() throws Exception {
        mockMvc.perform(post("/vats")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validVatJson()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void refusesUserVatCreation() throws Exception {
        mockMvc.perform(post("/vats")
                        .with(jwt().authorities(
                                new SimpleGrantedAuthority("ROLE_USER")
                        ))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validVatJson()))
                .andExpect(status().isForbidden());
    }

    @Test
    void allowsAdminVatCreation() throws Exception {
        UUID vatId = UUID.randomUUID();

        when(vatService.create(any(VatRequest.class))).thenReturn(
                new Vat(vatId, "TVA standard", new BigDecimal("20.00"), "FR")
        );

        mockMvc.perform(post("/vats")
                        .with(jwt().authorities(
                                new SimpleGrantedAuthority("ROLE_ADMIN")
                        ))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validVatJson()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.vatId").value(vatId.toString()));
    }

    @Test
    void refusesAuthenticatedCallerWithoutRole() throws Exception {
        mockMvc.perform(get("/vats")
                        .with(jwt().authorities(List.of())))
                .andExpect(status().isForbidden());
    }

    private String validVatJson() {
        return """
                {
                  "label": "TVA standard",
                  "rate": 20.00,
                  "country": "FR"
                }
                """;
    }
}