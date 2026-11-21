package fr.flowershop.productservice.integration.controllers;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.dto.AttributeCreatedResponse;
import fr.flowershop.productservice.dto.AttributeRequest;
import fr.flowershop.productservice.dto.AttributeTranslationRequest;
import fr.flowershop.productservice.dto.ProductCreatedResponse;
import fr.flowershop.productservice.dto.ProductRequest;
import fr.flowershop.productservice.dto.ProductTranslationRequest;
import fr.flowershop.productservice.dto.VariantAttributeValueRequest;
import fr.flowershop.productservice.dto.VariantAttributesUpdateRequest;
import fr.flowershop.productservice.dto.VariantCreatedResponse;
import fr.flowershop.productservice.dto.VariantRequest;
import fr.flowershop.productservice.dto.VatRequest;
import fr.flowershop.productservice.models.Vat;
import fr.flowershop.productservice.services.AttributeService;
import fr.flowershop.productservice.services.ProductService;
import fr.flowershop.productservice.services.VariantService;
import fr.flowershop.productservice.services.VatService;
import fr.flowershop.productservice.support.PostgresTestSupport;
import org.junit.jupiter.api.BeforeEach;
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

import java.math.BigDecimal;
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
class VariantControllerIntegrationTest extends PostgresTestSupport {

    private static final UUID FRENCH_ID = UUID.fromString("00000000-0000-4000-8000-000000000001");
    private static final UUID ENGLISH_ID = UUID.fromString("00000000-0000-4000-8000-000000000002");
    private static final UUID SPANISH_ID = UUID.fromString("00000000-0000-4000-8000-000000000003");
    private static final UUID ITALIAN_ID = UUID.fromString("00000000-0000-4000-8000-000000000004");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private VariantService variantService;

    @Autowired
    private ProductService productService;

    @Autowired
    private AttributeService attributeService;

    @Autowired
    private VatService vatService;

    private UUID productId;
    private UUID colorAttributeId;
    private UUID sizeAttributeId;

    @BeforeEach
    void setUp() {
        Vat vat = vatService.create(new VatRequest("Normal 20%", new BigDecimal("20.00"), "FR"));

        ProductCreatedResponse product = productService.create(new ProductRequest(
                vat.getVatId(),
                List.of(),
                List.of(
                        new ProductTranslationRequest(FRENCH_ID, "Rose", "Rose fraîche"),
                        new ProductTranslationRequest(ENGLISH_ID, "Rose", "Fresh rose"),
                        new ProductTranslationRequest(SPANISH_ID, "Rosa", "Rosa fresca"),
                        new ProductTranslationRequest(ITALIAN_ID, "Rosa", "Rosa fresca")
                )
        ));
        productId = product.productId();
        productService.setActive(productId, true);

        AttributeCreatedResponse colorAttr = attributeService.create(new AttributeRequest("COLOR", List.of(
                new AttributeTranslationRequest(FRENCH_ID, "Couleur"),
                new AttributeTranslationRequest(ENGLISH_ID, "Color"),
                new AttributeTranslationRequest(SPANISH_ID, "Color"),
                new AttributeTranslationRequest(ITALIAN_ID, "Colore")
        )));
        colorAttributeId = colorAttr.attributeId();

        AttributeCreatedResponse sizeAttr = attributeService.create(new AttributeRequest("SIZE", List.of(
                new AttributeTranslationRequest(FRENCH_ID, "Taille"),
                new AttributeTranslationRequest(ENGLISH_ID, "Size"),
                new AttributeTranslationRequest(SPANISH_ID, "Talla"),
                new AttributeTranslationRequest(ITALIAN_ID, "Taglia")
        )));
        sizeAttributeId = sizeAttr.attributeId();
    }

    @Test
    void createsVariantSuccessfully() throws Exception {
        VariantRequest request = new VariantRequest("ROSE-RED-50");

        mockMvc.perform(post("/products/{productId}/variants", productId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.variantId").isNotEmpty());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "   ", "A", "lowercase-sku", "SKU with spaces"})
    void rejectsCreationWithInvalidSku(String sku) throws Exception {
        VariantRequest request = new VariantRequest(sku);

        mockMvc.perform(post("/products/{productId}/variants", productId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsCreationWithUnknownProduct() throws Exception {
        VariantRequest request = new VariantRequest("SKU-UNKNOWN-PROD");

        mockMvc.perform(post("/products/{productId}/variants", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isNotFound());
    }

    @Test
    void rejectsCreationWithDeletedProduct() throws Exception {
        productService.delete(productId);

        VariantRequest request = new VariantRequest("SKU-DELETED-PROD");

        mockMvc.perform(post("/products/{productId}/variants", productId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isNotFound());
    }

    @Test
    void rejectsCreationWithDuplicateSku() throws Exception {
        variantService.create(productId, new VariantRequest("DUPLICATE-SKU")).orElseThrow();

        VariantRequest request = new VariantRequest("DUPLICATE-SKU");

        mockMvc.perform(post("/products/{productId}/variants", productId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Variant SKU already exists"));
    }

    @Test
    void returnsVariantDetail() throws Exception {
        VariantCreatedResponse created = variantService.create(productId, new VariantRequest("ROSE-001")).orElseThrow();

        mockMvc.perform(get("/variants/{variantId}", created.variantId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.variantId").value(created.variantId().toString()))
                .andExpect(jsonPath("$.productId").value(productId.toString()))
                .andExpect(jsonPath("$.sku").value("ROSE-001"))
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    void returnsNotFoundForUnknownVariant() throws Exception {
        mockMvc.perform(get("/variants/{variantId}", UUID.randomUUID()))
                .andExpect(status().isNotFound());
    }

    @Test
    void hidesInactiveVariantUnlessIncluded() throws Exception {
        VariantCreatedResponse created = variantService.create(productId, new VariantRequest("ROSE-INACT")).orElseThrow();
        variantService.setActive(created.variantId(), false);

        mockMvc.perform(get("/variants/{variantId}", created.variantId()))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/variants/{variantId}", created.variantId())
                        .param("includeInactive", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
    }

    @Test
    void listsVariantsOfProduct() throws Exception {
        variantService.create(productId, new VariantRequest("ROSE-001")).orElseThrow();
        variantService.create(productId, new VariantRequest("ROSE-002")).orElseThrow();

        mockMvc.perform(get("/products/{productId}/variants", productId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].sku").value("ROSE-001"))
                .andExpect(jsonPath("$[1].sku").value("ROSE-002"));
    }

    @Test
    void updatesVariantSku() throws Exception {
        VariantCreatedResponse created = variantService.create(productId, new VariantRequest("SKU-OLD")).orElseThrow();

        VariantRequest update = new VariantRequest("SKU-NEW");

        mockMvc.perform(put("/variants/{variantId}", created.variantId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(update)))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/variants/{variantId}", created.variantId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sku").value("SKU-NEW"));
    }

    @Test
    void deactivatesAndReactivatesVariant() throws Exception {
        VariantCreatedResponse created = variantService.create(productId, new VariantRequest("SKU-TOGGLE")).orElseThrow();

        mockMvc.perform(patch("/variants/{variantId}/active", created.variantId())
                        .param("active", "false"))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/variants/{variantId}", created.variantId()))
                .andExpect(status().isNotFound());

        mockMvc.perform(patch("/variants/{variantId}/active", created.variantId())
                        .param("active", "true"))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/variants/{variantId}", created.variantId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    void deletesVariant() throws Exception {
        VariantCreatedResponse created = variantService.create(productId, new VariantRequest("SKU-DEL")).orElseThrow();

        mockMvc.perform(delete("/variants/{variantId}", created.variantId()))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/variants/{variantId}", created.variantId())
                        .param("includeInactive", "true"))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/variants/{variantId}", created.variantId()))
                .andExpect(status().isNotFound());
    }

    @Test
    void associatesAttributesToVariant() throws Exception {
        VariantCreatedResponse created = variantService.create(productId, new VariantRequest("SKU-ATTRS")).orElseThrow();

        VariantAttributesUpdateRequest request = new VariantAttributesUpdateRequest(List.of(
                new VariantAttributeValueRequest(colorAttributeId, "Rouge"),
                new VariantAttributeValueRequest(sizeAttributeId, "50 cm")
        ));

        mockMvc.perform(put("/variants/{variantId}/attributes", created.variantId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/variants/{variantId}/attributes", created.variantId())
                        .header("Accept-Language", "fr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].name").value("Couleur"))
                .andExpect(jsonPath("$[0].value").value("Rouge"))
                .andExpect(jsonPath("$[1].name").value("Taille"))
                .andExpect(jsonPath("$[1].value").value("50 cm"));
    }

    @Test
    void rejectsNullElementInAttributesList() throws Exception {
        VariantCreatedResponse created = variantService.create(
                productId,
                new VariantRequest("SKU-NULL-ATTR")
        ).orElseThrow();

        mockMvc.perform(put("/variants/{variantId}/attributes", created.variantId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"attributes": [null]}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void hidesAttributesOfInactiveVariantUnlessIncluded() throws Exception {
        VariantCreatedResponse created = variantService.create(productId, new VariantRequest("SKU-INACT-ATTRS")).orElseThrow();

        VariantAttributesUpdateRequest request = new VariantAttributesUpdateRequest(List.of(
                new VariantAttributeValueRequest(colorAttributeId, "Rouge")
        ));
        variantService.updateAttributes(created.variantId(), request);
        variantService.setActive(created.variantId(), false);

        mockMvc.perform(get("/variants/{variantId}/attributes", created.variantId())
                        .header("Accept-Language", "fr"))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/variants/{variantId}/attributes", created.variantId())
                        .param("includeInactive", "true")
                        .header("Accept-Language", "fr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void hidesAttributesOfInactiveProductUnlessIncluded() throws Exception {
        VariantCreatedResponse created = variantService.create(productId, new VariantRequest("SKU-PROD-INACT-ATTRS")).orElseThrow();

        VariantAttributesUpdateRequest request = new VariantAttributesUpdateRequest(List.of(
                new VariantAttributeValueRequest(colorAttributeId, "Rouge")
        ));
        variantService.updateAttributes(created.variantId(), request);
        productService.setActive(productId, false);

        mockMvc.perform(get("/variants/{variantId}/attributes", created.variantId())
                        .header("Accept-Language", "fr"))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/variants/{variantId}/attributes", created.variantId())
                        .param("includeInactive", "true")
                        .header("Accept-Language", "fr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void returnsVariantAttributesInItalian() throws Exception {
        VariantCreatedResponse created = variantService.create(productId, new VariantRequest("SKU-ATTRS-IT")).orElseThrow();

        VariantAttributesUpdateRequest request = new VariantAttributesUpdateRequest(List.of(
                new VariantAttributeValueRequest(colorAttributeId, "Rosso")
        ));

        variantService.updateAttributes(created.variantId(), request);

        mockMvc.perform(get("/variants/{variantId}/attributes", created.variantId())
                        .header("Accept-Language", "it"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value("Colore"))
                .andExpect(jsonPath("$[0].value").value("Rosso"));
    }

    @Test
    void removesAttributeFromVariant() throws Exception {
        VariantCreatedResponse created = variantService.create(productId, new VariantRequest("SKU-REM-ATTR")).orElseThrow();

        VariantAttributesUpdateRequest request = new VariantAttributesUpdateRequest(List.of(
                new VariantAttributeValueRequest(colorAttributeId, "Rouge")
        ));
        variantService.updateAttributes(created.variantId(), request);

        mockMvc.perform(delete("/variants/{variantId}/attributes/{attributeId}", created.variantId(), colorAttributeId))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/variants/{variantId}/attributes", created.variantId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void returnsAllVariantsWithAttributesMatrix() throws Exception {
        VariantCreatedResponse v1 = variantService.create(productId, new VariantRequest("MATRIX-1")).orElseThrow();
        variantService.updateAttributes(v1.variantId(), new VariantAttributesUpdateRequest(List.of(
                new VariantAttributeValueRequest(colorAttributeId, "Rouge")
        )));

        VariantCreatedResponse v2 = variantService.create(productId, new VariantRequest("MATRIX-2")).orElseThrow();
        variantService.updateAttributes(v2.variantId(), new VariantAttributesUpdateRequest(List.of(
                new VariantAttributeValueRequest(sizeAttributeId, "40 cm")
        )));

        mockMvc.perform(get("/products/{productId}/variants/attributes", productId)
                        .header("Accept-Language", "en"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].sku").value("MATRIX-1"))
                .andExpect(jsonPath("$[0].attributes[0].name").value("Color"))
                .andExpect(jsonPath("$[0].attributes[0].value").value("Rouge"))
                .andExpect(jsonPath("$[1].sku").value("MATRIX-2"))
                .andExpect(jsonPath("$[1].attributes[0].name").value("Size"))
                .andExpect(jsonPath("$[1].attributes[0].value").value("40 cm"));
    }

    @Test
    void rejectsUnsupportedLanguageInAttributesLookup() throws Exception {
        VariantCreatedResponse created = variantService.create(productId, new VariantRequest("SKU-LANG")).orElseThrow();

        mockMvc.perform(get("/variants/{variantId}/attributes", created.variantId())
                        .header("Accept-Language", "zz"))
                .andExpect(status().isBadRequest());
    }
}
