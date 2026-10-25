package fr.flowershop.productservice.controllers;

import fr.flowershop.productservice.dto.CategoryCreatedResponse;
import fr.flowershop.productservice.dto.CategoryRequest;
import fr.flowershop.productservice.dto.CategoryTranslationRequest;
import fr.flowershop.productservice.services.CategoryService;
import fr.flowershop.productservice.support.PostgresIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CategoryControllerIntegrationTest extends PostgresIntegrationTest {

    private static final UUID FRENCH_ID = UUID.fromString("00000000-0000-4000-8000-000000000001");

    private static final UUID ENGLISH_ID = UUID.fromString("00000000-0000-4000-8000-000000000002");

    private static final UUID SPANISH_ID = UUID.fromString("00000000-0000-4000-8000-000000000003");

    private static final UUID ITALIAN_ID = UUID.fromString("00000000-0000-4000-8000-000000000004");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CategoryService categoryService;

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
        CategoryCreatedResponse response = categoryService.create(
                new CategoryRequest(List.of(
                        new CategoryTranslationRequest(FRENCH_ID, "Plantes"),
                        new CategoryTranslationRequest(ENGLISH_ID, "Plants"),
                        new CategoryTranslationRequest(SPANISH_ID, "Plantas"),
                        new CategoryTranslationRequest(ITALIAN_ID, "Piante")
                ))
        );

        return response.categoryId();
    }
}