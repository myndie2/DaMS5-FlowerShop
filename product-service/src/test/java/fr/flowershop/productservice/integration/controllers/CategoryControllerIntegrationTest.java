package fr.flowershop.productservice.integration.controllers;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.dto.CategoryCreatedResponse;
import fr.flowershop.productservice.dto.CategoryRequest;
import fr.flowershop.productservice.dto.CategoryTranslationRequest;
import fr.flowershop.productservice.services.CategoryService;
import fr.flowershop.productservice.support.PostgresTestSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.test.context.support.WithMockUser;
import tools.jackson.databind.ObjectMapper;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.test.context.TestSecurityContextHolder;

import java.util.List;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@WithMockUser(roles = "ADMIN")
@Tag("integration")
class CategoryControllerIntegrationTest extends PostgresTestSupport {

    private static final UUID FRENCH_ID = UUID.fromString("00000000-0000-4000-8000-000000000001");

    private static final UUID ENGLISH_ID = UUID.fromString("00000000-0000-4000-8000-000000000002");

    private static final UUID SPANISH_ID = UUID.fromString("00000000-0000-4000-8000-000000000003");

    private static final UUID ITALIAN_ID = UUID.fromString("00000000-0000-4000-8000-000000000004");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CategoryService categoryService;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void createsCategoryAndReturnsItsId() throws Exception {
        mockMvc.perform(post("/categories")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "translations": [
                                    {
                                      "languageId": "%s",
                                      "name": "Plantes"
                                    },
                                    {
                                      "languageId": "%s",
                                      "name": "Plants"
                                    },
                                    {
                                      "languageId": "%s",
                                      "name": "Plantas"
                                    },
                                    {
                                      "languageId": "%s",
                                      "name": "Piante"
                                    }
                                  ]
                                }
                                """.formatted(
                                FRENCH_ID,
                                ENGLISH_ID,
                                SPANISH_ID,
                                ITALIAN_ID
                        )))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.categoryId").isNotEmpty())
                .andExpect(jsonPath("$.name").doesNotExist())
                .andExpect(jsonPath("$.languageId").doesNotExist());
    }

    @Test
    void returnsFrenchByDefault() throws Exception {
        UUID categoryId = createTestCategory();

        mockMvc.perform(get("/categories/{categoryId}", categoryId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categoryId").value(categoryId.toString()))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.languageId").value(FRENCH_ID.toString()))
                .andExpect(jsonPath("$.name").value("Plantes"));
    }

    @Test
    void selectsLanguageFromWeightedPreferences() throws Exception {
        UUID categoryId = createTestCategory();

        mockMvc.perform(get("/categories/{categoryId}", categoryId)
                        .header("Accept-Language", "it-IT,en;q=0.8"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.languageId").value(ITALIAN_ID.toString()))
                .andExpect(jsonPath("$.name").value("Piante"));
    }

    @Test
    void listsCategoriesInRequestedLanguage() throws Exception {
        UUID categoryId = createTestCategory();

        mockMvc.perform(get("/categories")
                        .header("Accept-Language", "es"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].categoryId").value(categoryId.toString()))
                .andExpect(jsonPath("$[0].languageId").value(SPANISH_ID.toString()))
                .andExpect(jsonPath("$[0].name").value("Plantas"));
    }

    @Test
    void rejectsUnsupportedLanguage() throws Exception {
        UUID categoryId = createTestCategory();

        mockMvc.perform(get("/categories/{categoryId}", categoryId)
                        .header("Accept-Language", "zz"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void returnsNotFoundForUnknownCategory() throws Exception {
        mockMvc.perform(get("/categories/{categoryId}", UUID.randomUUID()))
                .andExpect(status().isNotFound());
    }

    // Prépare une catégorie complète pour les tests de consultation.
    private UUID createTestCategory() {
        SecurityContext previous = SecurityContextHolder.getContext();

        try {
            SecurityContextHolder.setContext(
                    TestSecurityContextHolder.getContext()
            );

            CategoryCreatedResponse response = categoryService.create(
                    new CategoryRequest(List.of(
                            new CategoryTranslationRequest(FRENCH_ID, "Plantes"),
                            new CategoryTranslationRequest(ENGLISH_ID, "Plants"),
                            new CategoryTranslationRequest(SPANISH_ID, "Plantas"),
                            new CategoryTranslationRequest(ITALIAN_ID, "Piante")
                    ))
            );

            return response.categoryId();
        } finally {
            SecurityContextHolder.setContext(previous);
        }
    }

    @Test
    void rejectsCreationWithMissingTranslation() throws Exception {
        CategoryRequest request = new CategoryRequest(List.of(
                new CategoryTranslationRequest(FRENCH_ID, "Plantes"),
                new CategoryTranslationRequest(ENGLISH_ID, "Plants"),
                new CategoryTranslationRequest(SPANISH_ID, "Plantas")
        ));

        mockMvc.perform(post("/categories")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsCreationWithDuplicateLanguage() throws Exception {
        CategoryRequest request = new CategoryRequest(List.of(
                new CategoryTranslationRequest(FRENCH_ID, "Plantes"),
                new CategoryTranslationRequest(ENGLISH_ID, "Plants"),
                new CategoryTranslationRequest(SPANISH_ID, "Plantas"),
                new CategoryTranslationRequest(FRENCH_ID, "Autre nom")
        ));

        mockMvc.perform(post("/categories")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsCreationWithUnknownLanguage() throws Exception {
        CategoryRequest request = new CategoryRequest(List.of(
                new CategoryTranslationRequest(FRENCH_ID, "Plantes"),
                new CategoryTranslationRequest(ENGLISH_ID, "Plants"),
                new CategoryTranslationRequest(SPANISH_ID, "Plantas"),
                new CategoryTranslationRequest(UUID.randomUUID(), "Piante")
        ));

        mockMvc.perform(post("/categories")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void rejectsInvalidNameOnCreationAndUpdate(String name) throws Exception {
        CategoryRequest request = new CategoryRequest(List.of(
                new CategoryTranslationRequest(FRENCH_ID, "Plantes"),
                new CategoryTranslationRequest(ENGLISH_ID, "Plants"),
                new CategoryTranslationRequest(SPANISH_ID, "Plantas"),
                new CategoryTranslationRequest(ITALIAN_ID, name)
        ));

        mockMvc.perform(post("/categories")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());

        UUID categoryId = createTestCategory();

        CategoryTranslationRequest update =
                new CategoryTranslationRequest(ITALIAN_ID, name);

        mockMvc.perform(put("/categories/{categoryId}/translations", categoryId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(update)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsCreationWithoutTranslations() throws Exception {
        mockMvc.perform(post("/categories")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"translations": []}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void updatesOneTranslation() throws Exception {
        UUID categoryId = createTestCategory();

        CategoryTranslationRequest request =
                new CategoryTranslationRequest(ITALIAN_ID, "Piante da interno");

        mockMvc.perform(put("/categories/{categoryId}/translations", categoryId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categoryId").value(categoryId.toString()))
                .andExpect(jsonPath("$.languageId").value(ITALIAN_ID.toString()))
                .andExpect(jsonPath("$.name").value("Piante da interno"));

        // Le nom français reste inchangé.
        mockMvc.perform(get("/categories/{categoryId}", categoryId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Plantes"));
    }

    @Test
    void deactivatesAndReactivatesCategory() throws Exception {
        UUID categoryId = createTestCategory();

        mockMvc.perform(patch("/categories/{categoryId}/active", categoryId)
                        .param("active", "false"))
                .andExpect(status().isNoContent());

        // La catégorie est masquée dans la boutique.
        mockMvc.perform(get("/categories/{categoryId}", categoryId))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        // Elle reste accessible pour sa gestion.
        mockMvc.perform(get("/categories/{categoryId}", categoryId)
                        .param("includeInactive", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        mockMvc.perform(get("/categories")
                        .param("includeInactive", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].active").value(false));

        mockMvc.perform(patch("/categories/{categoryId}/active", categoryId)
                        .param("active", "true"))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/categories/{categoryId}", categoryId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    void deletesCategory() throws Exception {
        UUID categoryId = createTestCategory();

        mockMvc.perform(delete("/categories/{categoryId}", categoryId))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/categories/{categoryId}", categoryId)
                        .param("includeInactive", "true"))
                .andExpect(status().isNotFound());
    }

    @Test
    void returnsNotFoundWhenUpdatingUnknownCategory() throws Exception {
        CategoryTranslationRequest request =
                new CategoryTranslationRequest(ITALIAN_ID, "Piante");

        mockMvc.perform(put(
                        "/categories/{categoryId}/translations",
                        UUID.randomUUID()
                )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isNotFound());
    }

    @Test
    void returnsNotFoundWhenChangingStateOfUnknownCategory() throws Exception {
        mockMvc.perform(patch(
                        "/categories/{categoryId}/active",
                        UUID.randomUUID()
                ).param("active", "false"))
                .andExpect(status().isNotFound());
    }

    @Test
    void returnsNotFoundWhenDeletingUnknownCategory() throws Exception {
        mockMvc.perform(delete("/categories/{categoryId}", UUID.randomUUID()))
                .andExpect(status().isNotFound());
    }
}