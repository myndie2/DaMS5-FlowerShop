package fr.flowershop.productservice.integration.controllers;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.dto.AttributeCreatedResponse;
import fr.flowershop.productservice.dto.AttributeRequest;
import fr.flowershop.productservice.dto.AttributeTranslationRequest;
import fr.flowershop.productservice.services.AttributeService;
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

import java.util.List;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@WithMockUser(roles = "ADMIN")
@Tag("integration")
class AttributeControllerIntegrationTest extends PostgresTestSupport {

    private static final UUID FRENCH_ID =
            UUID.fromString("00000000-0000-4000-8000-000000000001");

    private static final UUID ENGLISH_ID =
            UUID.fromString("00000000-0000-4000-8000-000000000002");

    private static final UUID SPANISH_ID =
            UUID.fromString("00000000-0000-4000-8000-000000000003");

    private static final UUID ITALIAN_ID =
            UUID.fromString("00000000-0000-4000-8000-000000000004");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AttributeService attributeService;

    @Test
    void createsAttributeAndReturnsItsId() throws Exception {
        AttributeRequest request = new AttributeRequest("COLOR", validTranslations());

        mockMvc.perform(post("/attributes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.attributeId").isNotEmpty())
                .andExpect(jsonPath("$.code").doesNotExist())
                .andExpect(jsonPath("$.name").doesNotExist())
                .andExpect(jsonPath("$.languageId").doesNotExist());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "   ", "A", "color", "COLOR-RED", "COLOR RED"})
    void rejectsCreationWithInvalidCode(String code) throws Exception {
        AttributeRequest request = new AttributeRequest(code, validTranslations());

        mockMvc.perform(post("/attributes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsCreationWithoutTranslations() throws Exception {
        mockMvc.perform(post("/attributes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code": "COLOR", "translations": []}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsCreationWithMissingTranslation() throws Exception {
        AttributeRequest request = new AttributeRequest("COLOR", List.of(
                new AttributeTranslationRequest(FRENCH_ID, "Couleur"),
                new AttributeTranslationRequest(ENGLISH_ID, "Color"),
                new AttributeTranslationRequest(SPANISH_ID, "Color")
        ));

        mockMvc.perform(post("/attributes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsCreationWithDuplicateLanguage() throws Exception {
        AttributeRequest request = new AttributeRequest("COLOR", List.of(
                new AttributeTranslationRequest(FRENCH_ID, "Couleur"),
                new AttributeTranslationRequest(ENGLISH_ID, "Color"),
                new AttributeTranslationRequest(SPANISH_ID, "Color"),
                new AttributeTranslationRequest(FRENCH_ID, "Autre nom")
        ));

        mockMvc.perform(post("/attributes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsCreationWithUnknownLanguage() throws Exception {
        AttributeRequest request = new AttributeRequest("COLOR", List.of(
                new AttributeTranslationRequest(FRENCH_ID, "Couleur"),
                new AttributeTranslationRequest(ENGLISH_ID, "Color"),
                new AttributeTranslationRequest(SPANISH_ID, "Color"),
                new AttributeTranslationRequest(UUID.randomUUID(), "Colore")
        ));

        mockMvc.perform(post("/attributes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsCreationWithDuplicateCode() throws Exception {
        createTestAttribute("COLOR");

        AttributeRequest duplicate = new AttributeRequest("COLOR", validTranslations());

        mockMvc.perform(post("/attributes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(duplicate)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Attribute code already exists"));
    }

    @Test
    void returnsFrenchByDefault() throws Exception {
        UUID attributeId = createTestAttribute("COLOR");

        mockMvc.perform(get("/attributes/{attributeId}", attributeId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attributeId").value(attributeId.toString()))
                .andExpect(jsonPath("$.code").value("COLOR"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.languageId").value(FRENCH_ID.toString()))
                .andExpect(jsonPath("$.name").value("Couleur"));
    }

    @Test
    void returnsAttributeInRequestedLanguage() throws Exception {
        UUID attributeId = createTestAttribute("COLOR");

        mockMvc.perform(get("/attributes/{attributeId}", attributeId)
                        .header("Accept-Language", "it"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attributeId").value(attributeId.toString()))
                .andExpect(jsonPath("$.code").value("COLOR"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.languageId").value(ITALIAN_ID.toString()))
                .andExpect(jsonPath("$.name").value("Colore"));
    }

    @Test
    void selectsLanguageFromWeightedPreferences() throws Exception {
        UUID attributeId = createTestAttribute("COLOR");

        mockMvc.perform(get("/attributes/{attributeId}", attributeId)
                        .header("Accept-Language", "it-IT,en;q=0.8"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.languageId").value(ITALIAN_ID.toString()))
                .andExpect(jsonPath("$.name").value("Colore"));
    }

    @Test
    void returnsNotFoundForUnknownAttribute() throws Exception {
        mockMvc.perform(get("/attributes/{attributeId}", UUID.randomUUID()))
                .andExpect(status().isNotFound());
    }

    @Test
    void hidesInactiveAttributeUnlessIncluded() throws Exception {
        UUID attributeId = createTestAttribute("COLOR");
        attributeService.setActive(attributeId, false);

        mockMvc.perform(get("/attributes/{attributeId}", attributeId))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/attributes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        mockMvc.perform(get("/attributes/{attributeId}", attributeId)
                        .param("includeInactive", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        mockMvc.perform(get("/attributes")
                        .param("includeInactive", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].active").value(false));
    }

    @Test
    void listsAttributesInRequestedLanguage() throws Exception {
        UUID attributeId = createTestAttribute("COLOR");

        mockMvc.perform(get("/attributes")
                        .header("Accept-Language", "es"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].attributeId").value(attributeId.toString()))
                .andExpect(jsonPath("$[0].code").value("COLOR"))
                .andExpect(jsonPath("$[0].languageId").value(SPANISH_ID.toString()))
                .andExpect(jsonPath("$[0].name").value("Color"));
    }

    @Test
    void listsInactiveAttributesOnlyWhenRequested() throws Exception {
        UUID activeId = createTestAttribute("COLOR");
        UUID inactiveId = createTestAttribute("SIZE");
        attributeService.setActive(inactiveId, false);

        mockMvc.perform(get("/attributes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].attributeId").value(activeId.toString()));

        mockMvc.perform(get("/attributes")
                        .param("includeInactive", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void updatesFullAttribute() throws Exception {
        UUID attributeId = createTestAttribute("COLOR");

        AttributeRequest update = new AttributeRequest("HUE", List.of(
                new AttributeTranslationRequest(FRENCH_ID, "Teinte"),
                new AttributeTranslationRequest(ENGLISH_ID, "Hue"),
                new AttributeTranslationRequest(SPANISH_ID, "Tono"),
                new AttributeTranslationRequest(ITALIAN_ID, "Tonalità")
        ));

        mockMvc.perform(put("/attributes/{attributeId}", attributeId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(update)))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/attributes/{attributeId}", attributeId)
                        .header("Accept-Language", "fr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("HUE"))
                .andExpect(jsonPath("$.name").value("Teinte"));
    }

    @Test
    void returnsNotFoundWhenUpdatingUnknownAttribute() throws Exception {
        AttributeRequest update = new AttributeRequest("HUE", validTranslations());

        mockMvc.perform(put("/attributes/{attributeId}", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(update)))
                .andExpect(status().isNotFound());
    }

    @Test
    void rejectsFullUpdateWithDuplicateCode() throws Exception {
        createTestAttribute("COLOR");
        UUID sizeId = createTestAttribute("SIZE");

        AttributeRequest update = new AttributeRequest("COLOR", validTranslations());

        mockMvc.perform(put("/attributes/{attributeId}", sizeId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(update)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Attribute code already exists"));
    }

    @Test
    void updatesOneTranslationViaPut() throws Exception {
        UUID attributeId = createTestAttribute("COLOR");

        AttributeTranslationRequest request =
                new AttributeTranslationRequest(ITALIAN_ID, "Tonalità");

        mockMvc.perform(put("/attributes/{attributeId}/translations", attributeId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attributeId").value(attributeId.toString()))
                .andExpect(jsonPath("$.code").value("COLOR"))
                .andExpect(jsonPath("$.languageId").value(ITALIAN_ID.toString()))
                .andExpect(jsonPath("$.name").value("Tonalità"));

        // Le nom français reste inchangé.
        mockMvc.perform(get("/attributes/{attributeId}", attributeId)
                        .header("Accept-Language", "fr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Couleur"));
    }

    @Test
    void updatesOneTranslationViaPatch() throws Exception {
        UUID attributeId = createTestAttribute("COLOR");

        AttributeTranslationRequest request =
                new AttributeTranslationRequest(ITALIAN_ID, "Tonalità");

        mockMvc.perform(patch("/attributes/{attributeId}/translations", attributeId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attributeId").value(attributeId.toString()))
                .andExpect(jsonPath("$.languageId").value(ITALIAN_ID.toString()))
                .andExpect(jsonPath("$.name").value("Tonalità"));
    }

    @Test
    void returnsNotFoundWhenUpdatingTranslationOfUnknownAttribute() throws Exception {
        AttributeTranslationRequest request =
                new AttributeTranslationRequest(ITALIAN_ID, "Colore");

        mockMvc.perform(put("/attributes/{attributeId}/translations", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void rejectsInvalidNameOnTranslationUpdate(String name) throws Exception {
        UUID attributeId = createTestAttribute("COLOR");

        AttributeTranslationRequest request =
                new AttributeTranslationRequest(ITALIAN_ID, name);

        mockMvc.perform(put("/attributes/{attributeId}/translations", attributeId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void deactivatesAndReactivatesAttribute() throws Exception {
        UUID attributeId = createTestAttribute("COLOR");

        mockMvc.perform(patch("/attributes/{attributeId}/active", attributeId)
                        .param("active", "false"))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/attributes/{attributeId}", attributeId))
                .andExpect(status().isNotFound());

        mockMvc.perform(patch("/attributes/{attributeId}/active", attributeId)
                        .param("active", "true"))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/attributes/{attributeId}", attributeId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    void returnsNotFoundWhenChangingStateOfUnknownAttribute() throws Exception {
        mockMvc.perform(patch("/attributes/{attributeId}/active", UUID.randomUUID())
                        .param("active", "false"))
                .andExpect(status().isNotFound());
    }

    @Test
    void deletesAttribute() throws Exception {
        UUID attributeId = createTestAttribute("COLOR");

        mockMvc.perform(delete("/attributes/{attributeId}", attributeId))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/attributes/{attributeId}", attributeId)
                        .param("includeInactive", "true"))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/attributes/{attributeId}", attributeId))
                .andExpect(status().isNotFound());
    }

    @Test
    void returnsNotFoundWhenDeletingUnknownAttribute() throws Exception {
        mockMvc.perform(delete("/attributes/{attributeId}", UUID.randomUUID()))
                .andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(strings = {"zz", "en;q=invalid"})
    void rejectsUnsupportedOrMalformedLanguage(String header) throws Exception {
        mockMvc.perform(get("/attributes")
                        .header("Accept-Language", header))
                .andExpect(status().isBadRequest());
    }

    private UUID createTestAttribute(String code) {
        AttributeCreatedResponse response = attributeService.create(
                new AttributeRequest(code, validTranslations())
        );

        return response.attributeId();
    }

    private List<AttributeTranslationRequest> validTranslations() {
        return List.of(
                new AttributeTranslationRequest(FRENCH_ID, "Couleur"),
                new AttributeTranslationRequest(ENGLISH_ID, "Color"),
                new AttributeTranslationRequest(SPANISH_ID, "Color"),
                new AttributeTranslationRequest(ITALIAN_ID, "Colore")
        );
    }
}
