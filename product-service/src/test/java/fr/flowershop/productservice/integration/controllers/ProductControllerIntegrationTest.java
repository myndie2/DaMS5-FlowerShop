package fr.flowershop.productservice.integration.controllers;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.dto.ProductCategoriesUpdateRequest;
import fr.flowershop.productservice.dto.ProductRequest;
import fr.flowershop.productservice.dto.ProductTranslationRequest;
import fr.flowershop.productservice.dto.ProductVatUpdateRequest;
import fr.flowershop.productservice.models.Category;
import fr.flowershop.productservice.models.Vat;
import fr.flowershop.productservice.repositories.CategoryRepository;
import fr.flowershop.productservice.repositories.VatRepository;
import fr.flowershop.productservice.services.ProductService;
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
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.test.context.TestSecurityContextHolder;
import tools.jackson.databind.ObjectMapper;
import fr.flowershop.productservice.models.Attribute;
import fr.flowershop.productservice.models.Variant;
import fr.flowershop.productservice.models.VariantAttribute;
import fr.flowershop.productservice.repositories.AttributeRepository;
import fr.flowershop.productservice.repositories.VariantRepository;
import fr.flowershop.productservice.repositories.VariantAttributeRepository;
import fr.flowershop.productservice.models.VariantPrice;
import fr.flowershop.productservice.models.VariantStock;
import fr.flowershop.productservice.repositories.VariantPriceRepository;
import fr.flowershop.productservice.repositories.VariantStockRepository;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.time.Instant;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import org.springframework.security.test.context.support.WithMockUser;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@WithMockUser(roles = "ADMIN")
@Tag("integration")
class ProductControllerIntegrationTest extends PostgresTestSupport {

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
    private ProductService productService;

    @Autowired
    private VatRepository vatRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private AttributeRepository attributeRepository;

    @Autowired
    private VariantRepository variantRepository;

    @Autowired
    private VariantAttributeRepository variantAttributeRepository;

    @Autowired
    private VariantPriceRepository variantPriceRepository;

    @Autowired
    private VariantStockRepository variantStockRepository;

    private UUID vatId;

    @Test
    void administrativeSearchFindsInactiveProductsAndInactiveSkusWithoutChangingPublicVisibility() throws Exception {
        UUID inactiveId = createTestProduct();
        UUID activeId = createActiveProductNamed("Rose");
        Variant variant = new Variant(inactiveId, "HIDDEN-SKU");
        variant.setActive(false);
        variantRepository.saveAndFlush(variant);

        mockMvc.perform(get("/admin/products").param("sort", "NAME_ASC").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products[0].productId").value(inactiveId.toString()))
                .andExpect(jsonPath("$.products[0].active").value(false))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(2));
        mockMvc.perform(get("/admin/products").param("page", "1").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products[0].productId").value(activeId.toString()));
        mockMvc.perform(get("/admin/products").param("sku", "hidden-sku").param("active", "false"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products[0].productId").value(inactiveId.toString()))
                .andExpect(jsonPath("$.totalElements").value(1));
        mockMvc.perform(get("/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.products[0].productId").value(activeId.toString()));
    }

    @Test
    void administrativeSearchFiltersCategoriesNamesStatusAndExcludesDeletedProducts() throws Exception {
        UUID firstId = createTestProduct();
        UUID otherCategory = createTestProduct();
        UUID activeMatch = createTestProduct();
        UUID otherName = createTestProduct();
        UUID deletedId = createTestProduct();
        Category category = categoryRepository.saveAndFlush(new Category(UUID.randomUUID()));
        var link = new ProductCategoriesUpdateRequest(List.of(category.getCategoryId()));
        productService.updateCategories(firstId, link);
        productService.updateCategories(activeMatch, link);
        productService.updateCategories(otherName, link);
        productService.updateCategories(deletedId, link);
        productService.updateTranslation(otherName,
                new ProductTranslationRequest(ENGLISH_ID, "Bouquet", null));
        productService.setActive(activeMatch, true);
        variantRepository.saveAndFlush(new Variant(firstId, "ADMIN-SKU-ACTIVE"));
        Variant inactiveVariant = new Variant(otherCategory, "ADMIN-SKU-INACTIVE");
        inactiveVariant.setActive(false);
        variantRepository.saveAndFlush(inactiveVariant);
        variantRepository.saveAndFlush(new Variant(deletedId, "ADMIN-SKU-DELETED"));
        productService.delete(deletedId);

        mockMvc.perform(get("/admin/products").param("categoryId", category.getCategoryId().toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(3));
        mockMvc.perform(get("/admin/products").param("sku", "admin-sku-active"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.products[0].productId").value(firstId.toString()));
        mockMvc.perform(get("/admin/products").param("sku", "admin-sku-inactive"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.products[0].productId").value(otherCategory.toString()));
        mockMvc.perform(get("/admin/products").param("sku", "admin-sku-deleted"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.products").isEmpty());

        mockMvc.perform(get("/admin/products").header("Accept-Language", "en")
                        .param("search", "candle").param("categoryId", category.getCategoryId().toString())
                        .param("active", "false").param("sort", "NAME_DESC"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.products[0].productId").value(firstId.toString()))
                .andExpect(jsonPath("$.products[0].name").value("Candle"));
        mockMvc.perform(get("/admin/products").param("active", "true"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.products[0].productId").value(activeMatch.toString()));
        mockMvc.perform(get("/admin/products"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(4));
    }

    @ParameterizedTest
    @ValueSource(strings = {"page=-1", "size=101", "sort=PRICE_ASC", "active=invalid", "sku=!"})
    void rejectsInvalidAdministrativeSearch(String parameter) throws Exception {
        String[] parts = parameter.split("=", 2);
        mockMvc.perform(get("/admin/products").param(parts[0], parts[1]))
                .andExpect(status().isBadRequest());
    }

    @Test
    void administrativeSearchRejectsAnonymousAndUser() throws Exception {
        mockMvc.perform(get("/admin/products")
                        .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous()))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/admin/products")
                        .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user("reader").roles("USER")))
                .andExpect(status().isForbidden());
    }

    // Prépare la TVA nécessaire aux produits du test.
    @BeforeEach
    void prepareVat() {
        vatId = createVat("TVA standard", "20.00");
    }

    @Test
    void createsProductAndReturnsOnlyItsId() throws Exception {
        ProductRequest request =
                new ProductRequest(vatId, List.of(), validTranslations());

        mockMvc.perform(post("/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.productId").isNotEmpty())
                .andExpect(jsonPath("$.name").doesNotExist())
                .andExpect(jsonPath("$.languageId").doesNotExist());
    }

    @Test
    void returnsFrenchByDefault() throws Exception {
        UUID productId = createTestProduct();
        productService.setActive(productId, true);

        mockMvc.perform(get("/products/{productId}", productId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productId").value(productId.toString()))
                .andExpect(jsonPath("$.vatId").value(vatId.toString()))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.languageId").value(FRENCH_ID.toString()))
                .andExpect(jsonPath("$.name").value("Bougie"))
                .andExpect(jsonPath("$.description").value("Cire végétale"))
                .andExpect(jsonPath("$.categoryIds").isEmpty());
    }

    @Test
    void selectsLanguageFromWeightedPreferences() throws Exception {
        UUID productId = createTestProduct();

        mockMvc.perform(get("/products/{productId}", productId)
                        .param("includeInactive", "true")
                        .header("Accept-Language", "it-IT,en;q=0.8"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.languageId").value(ITALIAN_ID.toString()))
                .andExpect(jsonPath("$.name").value("Candela"));
    }

    @Test
    void hidesInactiveProductsFromPublicSearch() throws Exception {
        UUID productId = createTestProduct();

        mockMvc.perform(get("/products/{productId}", productId))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/products")
                        .param("includeInactive", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products").isEmpty())
                .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(get("/products/{productId}", productId)
                        .param("includeInactive", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
    }

    @ParameterizedTest
    @ValueSource(strings = {"zz", "en;q=invalid"})
    void rejectsUnsupportedOrMalformedLanguage(String header) throws Exception {
        mockMvc.perform(get("/products")
                        .header("Accept-Language", header))
                .andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void rejectsInvalidNameOnCreationAndUpdate(String name) throws Exception {
        List<ProductTranslationRequest> translations =
                new ArrayList<>(validTranslations());

        translations.set(3, new ProductTranslationRequest(
                ITALIAN_ID, name, null
        ));

        mockMvc.perform(post("/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ProductRequest(vatId, List.of(), translations)
                        )))
                .andExpect(status().isBadRequest());

        UUID productId = createTestProduct();

        mockMvc.perform(put("/products/{productId}/translations", productId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ProductTranslationRequest(ITALIAN_ID, name, null)
                        )))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsCreationWithoutRequiredFields() throws Exception {
        mockMvc.perform(post("/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsCreationWithMissingTranslation() throws Exception {
        List<ProductTranslationRequest> translations =
                new ArrayList<>(validTranslations());

        translations.remove(3);

        mockMvc.perform(post("/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ProductRequest(vatId, List.of(), translations)
                        )))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsUnknownVat() throws Exception {
        ProductRequest request = new ProductRequest(
                UUID.randomUUID(), List.of(), validTranslations()
        );

        mockMvc.perform(post("/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Unknown VAT rate"));
    }

    @Test
    void updatesOneTranslation() throws Exception {
        UUID productId = createTestProduct();

        ProductTranslationRequest request = new ProductTranslationRequest(
                ITALIAN_ID,
                "Candela profumata",
                "Cera vegetale profumata"
        );

        mockMvc.perform(put("/products/{productId}/translations", productId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.languageId").value(ITALIAN_ID.toString()))
                .andExpect(jsonPath("$.name").value("Candela profumata"))
                .andExpect(jsonPath("$.description")
                        .value("Cera vegetale profumata"));

        mockMvc.perform(get("/products/{productId}", productId)
                        .param("includeInactive", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Bougie"));
    }

    @Test
    void updatesVatAndCategoriesIndependently() throws Exception {
        UUID productId = createTestProduct();
        UUID newVatId = createVat("TVA réduite", "5.50");

        Category category = categoryRepository.saveAndFlush(
                new Category(UUID.randomUUID())
        );

        mockMvc.perform(put("/products/{productId}/categories", productId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ProductCategoriesUpdateRequest(
                                        List.of(category.getCategoryId())
                                )
                        )))
                .andExpect(status().isNoContent());

        mockMvc.perform(put("/products/{productId}/vat", productId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ProductVatUpdateRequest(newVatId)
                        )))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/products/{productId}", productId)
                        .param("includeInactive", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.vatId").value(newVatId.toString()))
                .andExpect(jsonPath("$.categoryIds.length()").value(1))
                .andExpect(jsonPath("$.categoryIds[0]")
                        .value(category.getCategoryId().toString()));

        mockMvc.perform(put("/products/{productId}/categories", productId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ProductCategoriesUpdateRequest(List.of())
                        )))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/products/{productId}", productId)
                        .param("includeInactive", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.vatId").value(newVatId.toString()))
                .andExpect(jsonPath("$.categoryIds").isEmpty());
    }

    @Test
    void activatesAndDeactivatesProduct() throws Exception {
        UUID productId = createTestProduct();

        mockMvc.perform(patch("/products/{productId}/active", productId)
                        .param("active", "true"))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/products/{productId}", productId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));

        mockMvc.perform(patch("/products/{productId}/active", productId)
                        .param("active", "false"))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/products/{productId}", productId))
                .andExpect(status().isNotFound());
    }

    @Test
    void deletesProductAndRefusesReactivation() throws Exception {
        UUID productId = createTestProduct();

        mockMvc.perform(delete("/products/{productId}", productId))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/products/{productId}", productId)
                        .param("includeInactive", "true"))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/products")
                        .param("includeInactive", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products").isEmpty())
                .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(patch("/products/{productId}/active", productId)
                        .param("active", "true"))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/products/{productId}", productId))
                .andExpect(status().isNotFound());
    }

    @Test
    void returnsNotFoundForUnknownProductOnEveryOperation() throws Exception {
        UUID productId = UUID.randomUUID();

        mockMvc.perform(get("/products/{productId}", productId))
                .andExpect(status().isNotFound());

        mockMvc.perform(put("/products/{productId}/translations", productId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ProductTranslationRequest(FRENCH_ID, "Bougie", null)
                        )))
                .andExpect(status().isNotFound());

        mockMvc.perform(put("/products/{productId}/vat", productId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ProductVatUpdateRequest(vatId)
                        )))
                .andExpect(status().isNotFound());

        mockMvc.perform(put("/products/{productId}/categories", productId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ProductCategoriesUpdateRequest(List.of())
                        )))
                .andExpect(status().isNotFound());

        mockMvc.perform(patch("/products/{productId}/active", productId)
                        .param("active", "false"))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/products/{productId}", productId))
                .andExpect(status().isNotFound());
    }

    @Test
    void rejectsNullVatOnCreationAndUpdate() throws Exception {
        ProductRequest request = new ProductRequest(
                null, List.of(), validTranslations()
        );

        mockMvc.perform(post("/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());

        UUID productId = createTestProduct();

        mockMvc.perform(put("/products/{productId}/vat", productId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsNullCategoryListOnCreationAndUpdate() throws Exception {
        ProductRequest request = new ProductRequest(
                vatId, null, validTranslations()
        );

        mockMvc.perform(post("/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());

        UUID productId = createTestProduct();

        mockMvc.perform(put("/products/{productId}/categories", productId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsNullCategoryInsideListOnCreationAndUpdate() throws Exception {
        List<UUID> categoryIds = new ArrayList<>();
        categoryIds.add(null);

        ProductRequest request = new ProductRequest(
                vatId, categoryIds, validTranslations()
        );

        mockMvc.perform(post("/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());

        UUID productId = createTestProduct();

        mockMvc.perform(put("/products/{productId}/categories", productId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ProductCategoriesUpdateRequest(categoryIds)
                        )))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsNullOrEmptyTranslations() throws Exception {
        ProductRequest nullTranslations =
                new ProductRequest(vatId, List.of(), null);

        ProductRequest emptyTranslations =
                new ProductRequest(vatId, List.of(), List.of());

        for (ProductRequest request : List.of(
                nullTranslations,
                emptyTranslations
        )) {
            mockMvc.perform(post("/products")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void rejectsNullTranslationInsideList() throws Exception {
        List<ProductTranslationRequest> translations =
                new ArrayList<>(validTranslations());

        translations.set(3, null);

        mockMvc.perform(post("/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ProductRequest(vatId, List.of(), translations)
                        )))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsNullLanguageOnCreationAndUpdate() throws Exception {
        List<ProductTranslationRequest> translations =
                new ArrayList<>(validTranslations());

        ProductTranslationRequest invalid =
                new ProductTranslationRequest(null, "Bougie", null);

        translations.set(3, invalid);

        mockMvc.perform(post("/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ProductRequest(vatId, List.of(), translations)
                        )))
                .andExpect(status().isBadRequest());

        UUID productId = createTestProduct();

        mockMvc.perform(put("/products/{productId}/translations", productId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsNameLongerThanOneHundredCharacters() throws Exception {
        ProductTranslationRequest invalid = new ProductTranslationRequest(
                ITALIAN_ID,
                "a".repeat(101),
                null
        );

        List<ProductTranslationRequest> translations =
                new ArrayList<>(validTranslations());

        translations.set(3, invalid);

        mockMvc.perform(post("/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ProductRequest(vatId, List.of(), translations)
                        )))
                .andExpect(status().isBadRequest());

        UUID productId = createTestProduct();

        mockMvc.perform(put("/products/{productId}/translations", productId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void returnsEmptySearchPage() throws Exception {
        mockMvc.perform(get("/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products").isEmpty())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.totalPages").value(0));
    }

    @Test
    void rejectsInvalidSearchPageSize() throws Exception {
        mockMvc.perform(get("/products").param("size", "101"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsMalformedAttributeFilter() throws Exception {
        mockMvc.perform(get("/products")
                        .param("attribute", "couleur:rouge"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void matchesAllAttributesAndSkuOnTheSameVariant() throws Exception {
        Attribute color = attributeRepository.saveAndFlush(new Attribute("COLOR"));
        Attribute size = attributeRepository.saveAndFlush(new Attribute("SIZE"));

        UUID productId = createTestProduct();
        productService.setActive(productId, true);

        Variant redSmall = variantRepository.saveAndFlush(new Variant(productId, "ROSE-RED-S"));
        Variant whiteMedium = variantRepository.saveAndFlush(new Variant(productId, "ROSE-WHITE-M"));

        variantAttributeRepository.saveAllAndFlush(List.of(
                new VariantAttribute(
                        redSmall.getVariantId(),
                        color.getAttributeId(),
                        "Rouge"
                ),
                new VariantAttribute(
                        redSmall.getVariantId(),
                        size.getAttributeId(),
                        "S"
                ),
                new VariantAttribute(
                        whiteMedium.getVariantId(),
                        color.getAttributeId(),
                        "Blanc"
                ),
                new VariantAttribute(
                        whiteMedium.getVariantId(),
                        size.getAttributeId(),
                        "M"
                )
        ));

        String redFilter = color.getAttributeId() + ":rouge";
        String smallFilter = size.getAttributeId() + ":S";
        String mediumFilter = size.getAttributeId() + ":M";

        // Une variante possède bien les deux caractéristiques.
        mockMvc.perform(get("/products")
                        .param("attribute", redFilter, smallFilter))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products.length()").value(1))
                .andExpect(jsonPath("$.products[0].productId")
                        .value(productId.toString()))
                .andExpect(jsonPath("$.totalElements").value(1));

        // Rouge existe et M existe, mais sur deux variantes différentes.
        mockMvc.perform(get("/products")
                        .param("attribute", redFilter, mediumFilter))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products").isEmpty())
                .andExpect(jsonPath("$.totalElements").value(0));

        // Le SKU et la couleur correspondent à la même variante.
        mockMvc.perform(get("/products")
                        .param("sku", "ROSE-RED-S")
                        .param("attribute", redFilter))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products.length()").value(1));

        // La couleur existe sur le produit, mais pas sur le SKU demandé.
        mockMvc.perform(get("/products")
                        .param("sku", "ROSE-WHITE-M")
                        .param("attribute", redFilter))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products").isEmpty());
    }

    @Test
    void rejectsRepeatedAttributeFilters() throws Exception {
        UUID attributeId = UUID.randomUUID();

        mockMvc.perform(get("/products")
                        .param(
                                "attribute",
                                attributeId + ":rouge",
                                attributeId + ":blanc"
                        ))
                .andExpect(status().isBadRequest());
    }

    @Test
    void sortsAndPaginatesPublicProducts() throws Exception {
        UUID roseId = createActiveProductNamed("Rose");
        UUID bouquetId = createActiveProductNamed("Bouquet");
        UUID orchideeId = createActiveProductNamed("Orchidée");

        // Tri croissant par défaut, avec une page incomplète ensuite.
        mockMvc.perform(get("/products")
                        .param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products.length()").value(2))
                .andExpect(jsonPath("$.products[0].productId")
                        .value(bouquetId.toString()))
                .andExpect(jsonPath("$.products[1].productId")
                        .value(orchideeId.toString()))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2));

        mockMvc.perform(get("/products")
                        .param("page", "1")
                        .param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products.length()").value(1))
                .andExpect(jsonPath("$.products[0].productId")
                        .value(roseId.toString()))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.totalElements").value(3));

        // Tri décroissant explicitement demandé.
        mockMvc.perform(get("/products")
                        .param("sort", "NAME_DESC")
                        .param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products[0].productId")
                        .value(roseId.toString()))
                .andExpect(jsonPath("$.products[1].productId")
                        .value(orchideeId.toString()))
                .andExpect(jsonPath("$.totalElements").value(3));

        mockMvc.perform(get("/products")
                        .param("page", "2")
                        .param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products").isEmpty())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2));
    }

    @Test
    void searchesNameOnlyInSelectedLanguage() throws Exception {
        UUID productId = createTestProduct();
        productService.setActive(productId, true);

        mockMvc.perform(get("/products")
                        .header("Accept-Language", "en")
                        .param("search", "  ANDL  "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products.length()").value(1))
                .andExpect(jsonPath("$.products[0].productId")
                        .value(productId.toString()))
                .andExpect(jsonPath("$.products[0].name").value("Candle"))
                .andExpect(jsonPath("$.totalElements").value(1));

        // Le nom français ne doit pas correspondre en anglais.
        mockMvc.perform(get("/products")
                        .header("Accept-Language", "en")
                        .param("search", "Bougie"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products").isEmpty())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void combinesCategoryAndNameFilters() throws Exception {
        Category category = categoryRepository.saveAndFlush(
                new Category(UUID.randomUUID())
        );

        UUID matchingId = createActiveProductNamed("Rose");

        productService.updateCategories(
                matchingId,
                new ProductCategoriesUpdateRequest(
                        List.of(category.getCategoryId())
                )
        );

        // Même nom, mais sans la catégorie recherchée.
        createActiveProductNamed("Rose");

        mockMvc.perform(get("/products")
                        .param("search", "ros")
                        .param("categoryId", category.getCategoryId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products.length()").value(1))
                .andExpect(jsonPath("$.products[0].productId")
                        .value(matchingId.toString()))
                .andExpect(jsonPath("$.products[0].categoryIds[0]")
                        .value(category.getCategoryId().toString()))
                .andExpect(jsonPath("$.totalElements").value(1));

        mockMvc.perform(get("/products")
                        .param("categoryId", UUID.randomUUID().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products").isEmpty())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void publicCategorySearchExcludesInactiveAndDeletedCategories() throws Exception {
        Category activeCategory = categoryRepository.saveAndFlush(new Category(UUID.randomUUID()));
        Category inactiveCategory = categoryRepository.saveAndFlush(new Category(UUID.randomUUID()));
        Category deletedCategory = categoryRepository.saveAndFlush(new Category(UUID.randomUUID()));

        UUID activeCategoryProduct = createActiveProductNamed("Active category flower");
        UUID inactiveCategoryProduct = createActiveProductNamed("Inactive category flower");
        UUID deletedCategoryProduct = createActiveProductNamed("Deleted category flower");
        productService.updateCategories(activeCategoryProduct,
                new ProductCategoriesUpdateRequest(List.of(activeCategory.getCategoryId())));
        productService.updateCategories(inactiveCategoryProduct,
                new ProductCategoriesUpdateRequest(List.of(inactiveCategory.getCategoryId())));
        productService.updateCategories(deletedCategoryProduct,
                new ProductCategoriesUpdateRequest(List.of(deletedCategory.getCategoryId())));

        inactiveCategory.setActive(false);
        categoryRepository.saveAndFlush(inactiveCategory);
        deletedCategory.setActive(false);
        deletedCategory.setDeletedAt(Instant.now());
        categoryRepository.saveAndFlush(deletedCategory);

        mockMvc.perform(get("/products").param("categoryId", activeCategory.getCategoryId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products.length()").value(1))
                .andExpect(jsonPath("$.products[0].productId").value(activeCategoryProduct.toString()))
                .andExpect(jsonPath("$.totalElements").value(1));
        mockMvc.perform(get("/products").param("categoryId", inactiveCategory.getCategoryId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products").isEmpty())
                .andExpect(jsonPath("$.totalElements").value(0));
        mockMvc.perform(get("/products").param("categoryId", deletedCategory.getCategoryId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products").isEmpty())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void breaksEqualNameTiesByIdAcrossPages() throws Exception {
        UUID firstId = createActiveProductNamed("Rose");
        UUID secondId = createActiveProductNamed("Rose");

        List<String> expectedIds = new ArrayList<>(List.of(
                firstId.toString(),
                secondId.toString()
        ));
        expectedIds.sort(String::compareTo);

        for (int page = 0; page < expectedIds.size(); page++) {
            mockMvc.perform(get("/products")
                            .param("page", Integer.toString(page))
                            .param("size", "1"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.products.length()").value(1))
                    .andExpect(jsonPath("$.products[0].productId")
                            .value(expectedIds.get(page)))
                    .andExpect(jsonPath("$.totalElements").value(2))
                    .andExpect(jsonPath("$.totalPages").value(2));
        }
    }

    @Test
    void excludesInactiveAndDeletedVariantsFromSearch() throws Exception {
        UUID productId = createActiveProductNamed("Rose");

        Attribute color = attributeRepository.saveAndFlush(
                new Attribute("COLOR")
        );

        Variant inactive = new Variant(productId, "ROSE-INACTIVE");
        inactive.setActive(false);
        variantRepository.saveAndFlush(inactive);

        Variant deleted = new Variant(productId, "ROSE-DELETED");
        deleted.setActive(false);
        deleted.setDeletedAt(Instant.now());
        variantRepository.saveAndFlush(deleted);

        variantAttributeRepository.saveAllAndFlush(List.of(
                new VariantAttribute(
                        inactive.getVariantId(),
                        color.getAttributeId(),
                        "Rouge"
                ),
                new VariantAttribute(
                        deleted.getVariantId(),
                        color.getAttributeId(),
                        "Rouge"
                )
        ));

        // Aucun SKU masqué ne doit correspondre.
        for (String sku : List.of("ROSE-INACTIVE", "ROSE-DELETED")) {
            mockMvc.perform(get("/products").param("sku", sku))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.products").isEmpty());
        }

        // Les caractéristiques de variantes masquées ne comptent pas non plus.
        mockMvc.perform(get("/products")
                        .param("attribute", color.getAttributeId() + ":rouge"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products").isEmpty());

        // Sans filtre de variante, le produit actif reste consultable.
        mockMvc.perform(get("/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products.length()").value(1));
    }

    @Test
    void excludesInactiveAndDeletedAttributesFromSearch() throws Exception {
        UUID productId = createActiveProductNamed("Rose");

        Variant variant = variantRepository.saveAndFlush(
                new Variant(productId, "ROSE-RED")
        );

        Attribute inactive = new Attribute("COLOR");
        inactive.setActive(false);
        attributeRepository.saveAndFlush(inactive);

        Attribute deleted = new Attribute("SIZE");
        deleted.setActive(false);
        deleted.setDeletedAt(Instant.now());
        attributeRepository.saveAndFlush(deleted);

        variantAttributeRepository.saveAllAndFlush(List.of(
                new VariantAttribute(
                        variant.getVariantId(),
                        inactive.getAttributeId(),
                        "Rouge"
                ),
                new VariantAttribute(
                        variant.getVariantId(),
                        deleted.getAttributeId(),
                        "M"
                )
        ));

        mockMvc.perform(get("/products")
                        .param("attribute", inactive.getAttributeId() + ":rouge"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products").isEmpty());

        mockMvc.perform(get("/products")
                        .param("attribute", deleted.getAttributeId() + ":M"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products").isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "abc", "2147483648"})
    void rejectsInvalidSearchPage(String page) throws Exception {
        mockMvc.perform(get("/products").param("page", page))
                .andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "101", "abc"})
    void rejectsInvalidSearchSize(String size) throws Exception {
        mockMvc.perform(get("/products").param("size", size))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsInvalidSearchCriteria() throws Exception {
        mockMvc.perform(get("/products")
                        .param("search", "a".repeat(101)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/products")
                        .param("sku", "INVALID SKU"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/products")
                        .param("sort", "UNKNOWN"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/products")
                        .param("categoryId", "invalid"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/products")
                        .param("attribute", UUID.randomUUID() + ": "))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/products")
                        .param("attribute", UUID.randomUUID() + ":" + "a".repeat(256)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void filtersByInclusiveTtcPriceBounds() throws Exception {
        UUID productId = createActiveProductNamed("Rose");
        Variant variant = variantRepository.saveAndFlush(
                new Variant(productId, "ROSE-PRICE")
        );

        variantPriceRepository.saveAndFlush(new VariantPrice(
                variant.getVariantId(),
                new BigDecimal("20.00"),
                Instant.now()
        ));

        mockMvc.perform(get("/products")
                        .param("minPrice", "24.00")
                        .param("maxPrice", "24.00"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products.length()").value(1))
                .andExpect(jsonPath("$.products[0].productId")
                        .value(productId.toString()));

        mockMvc.perform(get("/products")
                        .param("maxPrice", "23.99"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products").isEmpty());

        mockMvc.perform(get("/products")
                        .param("minPrice", "24.01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products").isEmpty());
    }

    @Test
    void requiresPriceAndStockOnTheSameVariant() throws Exception {
        UUID productId = createActiveProductNamed("Rose");

        Variant cheap = variantRepository.saveAndFlush(
                new Variant(productId, "ROSE-CHEAP")
        );
        Variant expensive = variantRepository.saveAndFlush(
                new Variant(productId, "ROSE-EXPENSIVE")
        );

        variantPriceRepository.saveAllAndFlush(List.of(
                new VariantPrice(
                        cheap.getVariantId(),
                        new BigDecimal("10.00"),
                        Instant.now()
                ),
                new VariantPrice(
                        expensive.getVariantId(),
                        new BigDecimal("50.00"),
                        Instant.now()
                )
        ));

        // Seule la variante chère est en stock.
        variantStockRepository.saveAllAndFlush(List.of(
                new VariantStock(cheap.getVariantId(), 0, Instant.now()),
                new VariantStock(expensive.getVariantId(), 3, Instant.now())
        ));

        // La variante bon marché correspond si le stock n'est pas filtré.
        mockMvc.perform(get("/products").param("maxPrice", "20.00"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products.length()").value(1));

        // Le prix bas et le stock positif sont sur deux variantes différentes.
        mockMvc.perform(get("/products")
                        .param("maxPrice", "20.00")
                        .param("inStock", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products").isEmpty());

        // La variante chère satisfait bien les deux conditions.
        mockMvc.perform(get("/products")
                        .param("minPrice", "60.00")
                        .param("maxPrice", "60.00")
                        .param("inStock", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products.length()").value(1));
    }

    @Test
    void rejectsInvalidPriceBounds() throws Exception {
        mockMvc.perform(get("/products")
                        .param("minPrice", "-1"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/products")
                        .param("maxPrice", "10.001"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/products")
                        .param("minPrice", "30")
                        .param("maxPrice", "20"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/products")
                        .param("minPrice", "invalid"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void sortsByMinimumMatchingTtcPrice() throws Exception {
        UUID firstId = createActiveProductNamed("Rose");
        UUID secondId = createActiveProductNamed("Bouquet");

        Variant cheap = variantRepository.saveAndFlush(
                new Variant(firstId, "ROSE-CHEAP")
        );
        Variant expensive = variantRepository.saveAndFlush(
                new Variant(firstId, "ROSE-EXPENSIVE")
        );
        Variant medium = variantRepository.saveAndFlush(
                new Variant(secondId, "BOUQUET-MEDIUM")
        );

        variantPriceRepository.saveAllAndFlush(List.of(
                new VariantPrice(
                        cheap.getVariantId(), new BigDecimal("10.00"), Instant.now()
                ),
                new VariantPrice(
                        expensive.getVariantId(), new BigDecimal("50.00"), Instant.now()
                ),
                new VariantPrice(
                        medium.getVariantId(), new BigDecimal("20.00"), Instant.now()
                )
        ));

        // Aucun prix : ce produit est exclu uniquement du tri par prix.
        createActiveProductNamed("Sans prix");

        mockMvc.perform(get("/products").param("sort", "PRICE_ASC"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products.length()").value(2))
                .andExpect(jsonPath("$.products[0].productId").value(firstId.toString()))
                .andExpect(jsonPath("$.products[1].productId").value(secondId.toString()))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.products[0].fromPriceTtc").value(12.00))
                .andExpect(jsonPath("$.products[1].fromPriceTtc").value(24.00))
                .andExpect(jsonPath("$.products[0].currency").value("EUR"));

        mockMvc.perform(get("/products").param("sort", "PRICE_DESC"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products[0].productId").value(secondId.toString()))
                .andExpect(jsonPath("$.products[1].productId").value(firstId.toString()));

        mockMvc.perform(get("/products")
                        .param("sort", "PRICE_ASC")
                        .param("minPrice", "15.00"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products[0].productId").value(secondId.toString()))
                .andExpect(jsonPath("$.products[1].productId").value(firstId.toString()))
                .andExpect(jsonPath("$.products[0].fromPriceTtc").value(24.00))
                .andExpect(jsonPath("$.products[1].fromPriceTtc").value(60.00));
    }

    @Test
    void filtersAndDisplaysRoundedTtcPrice() throws Exception {
        UUID productId = createActiveProductNamed("Rose");
        Variant variant = variantRepository.saveAndFlush(
                new Variant(productId, "ROSE-ROUNDING")
        );

        // TVA de 20 % : 10,03 HT donne 12,036, arrondi à 12,04 TTC.
        variantPriceRepository.saveAndFlush(new VariantPrice(
                variant.getVariantId(),
                new BigDecimal("10.03"),
                Instant.now()
        ));

        mockMvc.perform(get("/products")
                        .param("minPrice", "12.04")
                        .param("maxPrice", "12.04"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products.length()").value(1))
                .andExpect(jsonPath("$.products[0].fromPriceTtc").value(12.04));

        mockMvc.perform(get("/products").param("maxPrice", "12.03"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products").isEmpty());
    }

    @Test
    void paginatesEqualPricesWithoutDuplicateProducts() throws Exception {
        UUID firstId = createActiveProductNamed("Rose");
        UUID secondId = createActiveProductNamed("Bouquet");

        Variant first = variantRepository.saveAndFlush(
                new Variant(firstId, "ROSE-FIRST")
        );
        Variant another = variantRepository.saveAndFlush(
                new Variant(firstId, "ROSE-SECOND")
        );
        Variant second = variantRepository.saveAndFlush(
                new Variant(secondId, "BOUQUET-FIRST")
        );

        // Deux variantes correspondantes du même produit ne doivent pas le dupliquer.
        variantPriceRepository.saveAllAndFlush(List.of(
                new VariantPrice(
                        first.getVariantId(), new BigDecimal("10.00"), Instant.now()
                ),
                new VariantPrice(
                        another.getVariantId(), new BigDecimal("10.00"), Instant.now()
                ),
                new VariantPrice(
                        second.getVariantId(), new BigDecimal("10.00"), Instant.now()
                )
        ));

        List<String> expectedIds = new ArrayList<>(List.of(
                firstId.toString(),
                secondId.toString()
        ));
        expectedIds.sort(String::compareTo);

        for (String sort : List.of("PRICE_ASC", "PRICE_DESC")) {
            for (int page = 0; page < expectedIds.size(); page++) {
                mockMvc.perform(get("/products")
                                .param("sort", sort)
                                .param("page", Integer.toString(page))
                                .param("size", "1"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.products.length()").value(1))
                        .andExpect(jsonPath("$.products[0].productId")
                                .value(expectedIds.get(page)))
                        .andExpect(jsonPath("$.products[0].fromPriceTtc").value(12.00))
                        .andExpect(jsonPath("$.totalElements").value(2))
                        .andExpect(jsonPath("$.totalPages").value(2));
            }
        }
    }


    // Crée un produit complet, inactif et sans catégorie.
    private UUID createTestProduct() {
        SecurityContext previous = SecurityContextHolder.getContext();

        try {
            SecurityContextHolder.setContext(TestSecurityContextHolder.getContext());

            return productService.create(
                    new ProductRequest(vatId, List.of(), validTranslations())
            ).productId();
        } finally {
            SecurityContextHolder.setContext(previous);
        }
    }

    // Prépare une TVA dans la base temporaire.
    private UUID createVat(String label, String rate) {
        UUID id = UUID.randomUUID();

        vatRepository.saveAndFlush(new Vat(
                id, label, new BigDecimal(rate), "FR"
        ));

        return id;
    }

    // Fournit les traductions correspondant au référentiel initial.
    private List<ProductTranslationRequest> validTranslations() {
        return List.of(
                new ProductTranslationRequest(
                        FRENCH_ID, "Bougie", "Cire végétale"
                ),
                new ProductTranslationRequest(
                        ENGLISH_ID, "Candle", "Plant-based wax"
                ),
                new ProductTranslationRequest(
                        SPANISH_ID, "Vela", "Cera vegetal"
                ),
                new ProductTranslationRequest(
                        ITALIAN_ID, "Candela", "Cera vegetale"
                )
        );
    }

    private UUID createActiveProductNamed(String name) {
        UUID productId = createTestProduct();

        productService.updateTranslation(productId, new ProductTranslationRequest(FRENCH_ID, name, null));
        productService.setActive(productId, true);

        return productId;
    }
}
