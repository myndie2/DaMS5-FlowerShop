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
import fr.flowershop.productservice.dto.VariantUpdateRequest;
import fr.flowershop.productservice.dto.VatRequest;
import fr.flowershop.productservice.models.Vat;
import fr.flowershop.productservice.models.Variant;
import fr.flowershop.productservice.repositories.VariantRepository;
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

import static org.junit.jupiter.api.Assertions.assertTrue;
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

    @Autowired
    private VariantRepository variantRepository;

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

        mockMvc.perform(get("/products/{productId}/variants", productId).param("includeInactive", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].sku").value("ROSE-RED-50"))
                .andExpect(jsonPath("$[0].active").value(false));
        mockMvc.perform(get("/products/{productId}/variants", productId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(get("/products/{productId}/variants/offers", productId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void createsInactiveVariantWithAttributesForAnInactiveProduct() throws Exception {
        assertTrue(productService.setActive(productId, false));
        mockMvc.perform(post("/products/{productId}/variants", productId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"ROSE-RED-50","attributes":[{"attributeId":"%s","value":" Rouge "}]}
                                """.formatted(colorAttributeId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.variantId").isNotEmpty());

        mockMvc.perform(get("/products/{productId}/variants/attributes", productId)
                        .param("includeInactive", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].sku").value("ROSE-RED-50"))
                .andExpect(jsonPath("$[0].active").value(false))
                .andExpect(jsonPath("$[0].attributes[0].value").value("Rouge"));
        mockMvc.perform(get("/products/{productId}/variants", productId))
                .andExpect(status().isNotFound());
    }

    @Test
    void rejectsInvalidNestedAttributeInCreationRequest() throws Exception {
        mockMvc.perform(post("/products/{productId}/variants", productId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sku":"ROSE-RED-50","attributes":[{"attributeId":"%s","value":" "}]}
                                """.formatted(colorAttributeId)))
                .andExpect(status().isBadRequest());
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
        assertTrue(setVariantActive(created.variantId(), true));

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
        setVariantActive(created.variantId(), false);

        mockMvc.perform(get("/variants/{variantId}", created.variantId()))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/variants/{variantId}", created.variantId())
                        .param("includeInactive", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
    }

    @Test
    void listsVariantsOfProduct() throws Exception {
        assertTrue(setVariantActive(variantService.create(productId, new VariantRequest("ROSE-001"))
                .orElseThrow().variantId(), true));
        assertTrue(setVariantActive(variantService.create(productId, new VariantRequest("ROSE-002"))
                .orElseThrow().variantId(), true));

        mockMvc.perform(get("/products/{productId}/variants", productId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].sku").value("ROSE-001"))
                .andExpect(jsonPath("$[1].sku").value("ROSE-002"));
    }

    @Test
    void updatesVariantSku() throws Exception {
        VariantCreatedResponse created = variantService.create(productId, new VariantRequest("SKU-OLD")).orElseThrow();
        assertTrue(setVariantActive(created.variantId(), true));

        var update = new VariantUpdateRequest("SKU-NEW", null, version(created.variantId()));

        mockMvc.perform(put("/variants/{variantId}", created.variantId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(update)))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/variants/{variantId}", created.variantId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sku").value("SKU-NEW"))
                .andExpect(jsonPath("$.version").doesNotExist());
    }

    @Test
    void editsSkuAndAttributesAtomicallyAndRejectsStaleRequestsOnBothPutRoutes() throws Exception {
        UUID variantId = variantService.create(productId, new VariantRequest("SKU-OLD")).orElseThrow().variantId();
        String change = """
                {"sku":"SKU-EDITED","attributes":[{"attributeId":"%s","value":"Rouge"}],"expectedVersion":0}
                """.formatted(colorAttributeId);
        mockMvc.perform(put("/variants/{variantId}", variantId).contentType(MediaType.APPLICATION_JSON).content(change))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/products/{productId}/variants/attributes", productId).param("includeInactive", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].sku").value("SKU-EDITED"))
                .andExpect(jsonPath("$[0].version").value(1))
                .andExpect(jsonPath("$[0].active").value(false))
                .andExpect(jsonPath("$[0].attributes[0].value").value("Rouge"));
        mockMvc.perform(put("/variants/{variantId}", variantId).contentType(MediaType.APPLICATION_JSON).content(change))
                .andExpect(status().isConflict());
        mockMvc.perform(put("/variants/{variantId}/attributes", variantId)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"attributes":[],"expectedVersion":0}
                                """))
                .andExpect(status().isConflict());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"sku\":\"SKU-NEW\"}", "{\"sku\":\"SKU-NEW\",\"expectedVersion\":-1}",
            "{\"sku\":\"SKU-NEW\",\"expectedVersion\":1.5}", "{\"sku\":\"SKU-NEW\",\"expectedVersion\":\"0\"}"})
    void rejectsMissingOrInvalidExpectedVersion(String json) throws Exception {
        UUID variantId = variantService.create(productId, new VariantRequest("SKU-OLD")).orElseThrow().variantId();
        mockMvc.perform(put("/variants/{variantId}", variantId).contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isBadRequest());
    }

    @Test
    void refusesEditsOfUnknownAndDeletedVariants() throws Exception {
        UUID variantId = variantService.create(productId, new VariantRequest("SKU-OLD")).orElseThrow().variantId();
        assertTrue(productService.delete(productId));
        for (UUID missing : List.of(variantId, UUID.randomUUID())) {
            mockMvc.perform(put("/variants/{variantId}", missing).contentType(MediaType.APPLICATION_JSON).content("""
                            {"sku":"SKU-NEW","expectedVersion":0}
                            """))
                    .andExpect(status().isNotFound());
        }
    }

    @Test
    void deactivatesAndReactivatesVariant() throws Exception {
        VariantCreatedResponse created = variantService.create(productId, new VariantRequest("SKU-TOGGLE")).orElseThrow();
        assertTrue(setVariantActive(created.variantId(), true));

        mockMvc.perform(patch("/variants/{variantId}/active", created.variantId())
                        .param("active", "false").param("expectedVersion", Long.toString(version(created.variantId()))))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/variants/{variantId}", created.variantId()))
                .andExpect(status().isNotFound());

        mockMvc.perform(patch("/variants/{variantId}/active", created.variantId())
                        .param("active", "true").param("expectedVersion", Long.toString(version(created.variantId()))))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/variants/{variantId}", created.variantId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    void deletesVariant() throws Exception {
        VariantCreatedResponse created = variantService.create(productId, new VariantRequest("SKU-DEL")).orElseThrow();
        assertTrue(setVariantActive(created.variantId(), true));

        mockMvc.perform(delete("/variants/{variantId}", created.variantId())
                        .param("expectedVersion", Long.toString(version(created.variantId()))))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/variants/{variantId}", created.variantId())
                        .param("includeInactive", "true"))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/variants/{variantId}", created.variantId())
                        .param("expectedVersion", Long.toString(version(created.variantId()))))
                .andExpect(status().isNotFound());
    }

    @Test
    void lifecycleChecksVersionAndKeepsNoOpsIdempotent() throws Exception {
        UUID variantId = variantService.create(productId, new VariantRequest("SKU-LIFECYCLE")).orElseThrow().variantId();
        for (boolean active : List.of(false, true, true, false, false)) {
            long before = version(variantId);
            mockMvc.perform(patch("/variants/{variantId}/active", variantId)
                            .param("active", String.valueOf(active))
                            .param("expectedVersion", Long.toString(before)))
                    .andExpect(status().isNoContent());
        }
        mockMvc.perform(get("/variants/{variantId}", variantId).param("includeInactive", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(2))
                .andExpect(jsonPath("$.active").value(false));
        mockMvc.perform(get("/products/{productId}/variants/offers", productId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(patch("/variants/{variantId}/active", variantId)
                        .param("active", "false").param("expectedVersion", "1"))
                .andExpect(status().isConflict());
        mockMvc.perform(delete("/variants/{variantId}", variantId).param("expectedVersion", "1"))
                .andExpect(status().isConflict());
        mockMvc.perform(delete("/variants/{variantId}", variantId).param("expectedVersion", "2"))
                .andExpect(status().isNoContent());
        mockMvc.perform(patch("/variants/{variantId}/active", variantId)
                        .param("active", "true").param("expectedVersion", "3"))
                .andExpect(status().isNotFound());
    }

    @Test
    void activatingVariantDoesNotPublishAnInactiveParent() throws Exception {
        assertTrue(productService.setActive(productId, false));
        UUID variantId = variantService.create(productId, new VariantRequest("SKU-HIDDEN")).orElseThrow().variantId();
        mockMvc.perform(patch("/variants/{variantId}/active", variantId)
                        .param("active", "true").param("expectedVersion", "0"))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/variants/{variantId}", variantId).param("includeInactive", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.version").value(1));
        mockMvc.perform(get("/variants/{variantId}", variantId)).andExpect(status().isNotFound());
        mockMvc.perform(get("/products/{productId}/variants/offers", productId)).andExpect(status().isNotFound());
        mockMvc.perform(delete("/products/{productId}", productId)).andExpect(status().isNoContent());
        mockMvc.perform(patch("/variants/{variantId}/active", variantId)
                        .param("active", "true").param("expectedVersion", "1"))
                .andExpect(status().isNotFound());
    }

    @Test
    void lifecycleRequiresANonNegativeIntegralVersion() throws Exception {
        UUID variantId = variantService.create(productId, new VariantRequest("SKU-REVISION")).orElseThrow().variantId();
        mockMvc.perform(delete("/variants/{variantId}", variantId)).andExpect(status().isBadRequest());
        mockMvc.perform(patch("/variants/{variantId}/active", variantId).param("active", "true"))
                .andExpect(status().isBadRequest());
        for (String invalid : List.of("-1", "0.1", "9223372036854775808")) {
            mockMvc.perform(delete("/variants/{variantId}", variantId).param("expectedVersion", invalid))
                    .andExpect(status().isBadRequest());
            mockMvc.perform(patch("/variants/{variantId}/active", variantId)
                            .param("active", "true").param("expectedVersion", invalid))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void associatesAttributesToVariant() throws Exception {
        VariantCreatedResponse created = variantService.create(productId, new VariantRequest("SKU-ATTRS")).orElseThrow();
        assertTrue(setVariantActive(created.variantId(), true));

        VariantAttributesUpdateRequest request = attributes(created.variantId(), List.of(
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
                                {"expectedVersion": 0, "attributes": [null]}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void hidesAttributesOfInactiveVariantUnlessIncluded() throws Exception {
        VariantCreatedResponse created = variantService.create(productId, new VariantRequest("SKU-INACT-ATTRS")).orElseThrow();

        VariantAttributesUpdateRequest request = attributes(created.variantId(), List.of(
                new VariantAttributeValueRequest(colorAttributeId, "Rouge")
        ));
        variantService.updateAttributes(created.variantId(), request);
        setVariantActive(created.variantId(), false);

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
        assertTrue(setVariantActive(created.variantId(), true));

        VariantAttributesUpdateRequest request = attributes(created.variantId(), List.of(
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
        assertTrue(setVariantActive(created.variantId(), true));

        VariantAttributesUpdateRequest request = attributes(created.variantId(), List.of(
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
        assertTrue(setVariantActive(created.variantId(), true));

        VariantAttributesUpdateRequest request = attributes(created.variantId(), List.of(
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
        assertTrue(setVariantActive(v1.variantId(), true));
        variantService.updateAttributes(v1.variantId(), attributes(v1.variantId(), List.of(
                new VariantAttributeValueRequest(colorAttributeId, "Rouge")
        )));

        VariantCreatedResponse v2 = variantService.create(productId, new VariantRequest("MATRIX-2")).orElseThrow();
        assertTrue(setVariantActive(v2.variantId(), true));
        variantService.updateAttributes(v2.variantId(), attributes(v2.variantId(), List.of(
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

    private long version(UUID variantId) {
        return variantRepository.findById(variantId).map(Variant::getVersion).orElseThrow();
    }

    private VariantAttributesUpdateRequest attributes(UUID variantId, List<VariantAttributeValueRequest> values) {
        return new VariantAttributesUpdateRequest(values, version(variantId));
    }
    private boolean setVariantActive(UUID variantId, boolean active) {
        return variantService.setActive(variantId, active, version(variantId));
    }
}
