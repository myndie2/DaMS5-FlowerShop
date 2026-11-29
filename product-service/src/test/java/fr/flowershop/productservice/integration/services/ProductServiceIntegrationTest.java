package fr.flowershop.productservice.integration.services;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.services.ProductService;
import fr.flowershop.productservice.services.CategoryService;
import fr.flowershop.productservice.dto.ProductCreatedResponse;
import fr.flowershop.productservice.dto.ProductRequest;
import fr.flowershop.productservice.dto.ProductTranslationRequest;
import fr.flowershop.productservice.dto.ProductResponse;
import fr.flowershop.productservice.dto.ProductCategoriesUpdateRequest;
import fr.flowershop.productservice.dto.ProductVatUpdateRequest;
import fr.flowershop.productservice.dto.ProductSearchCriteria;
import fr.flowershop.productservice.dto.ProductSort;
import fr.flowershop.productservice.models.Category;
import fr.flowershop.productservice.models.Product;
import fr.flowershop.productservice.models.ProductTranslation;
import fr.flowershop.productservice.models.ProductTranslationId;
import fr.flowershop.productservice.models.Vat;
import fr.flowershop.productservice.repositories.CategoryRepository;
import fr.flowershop.productservice.repositories.ProductCategoryRepository;
import fr.flowershop.productservice.repositories.ProductRepository;
import fr.flowershop.productservice.repositories.ProductTranslationRepository;
import fr.flowershop.productservice.repositories.VatRepository;
import fr.flowershop.productservice.support.PostgresTestSupport;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.test.context.support.WithMockUser;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
@WithMockUser(roles = "ADMIN")
@Tag("integration")
class ProductServiceIntegrationTest extends PostgresTestSupport {

    private static final UUID FRENCH_ID =
            UUID.fromString("00000000-0000-4000-8000-000000000001");

    private static final UUID ENGLISH_ID =
            UUID.fromString("00000000-0000-4000-8000-000000000002");

    private static final UUID SPANISH_ID =
            UUID.fromString("00000000-0000-4000-8000-000000000003");

    private static final UUID ITALIAN_ID =
            UUID.fromString("00000000-0000-4000-8000-000000000004");

    @Autowired
    private ProductService productService;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private ProductTranslationRepository translationRepository;

    @Autowired
    private ProductCategoryRepository productCategoryRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private VatRepository vatRepository;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private CategoryService categoryService;

    private UUID vatId;

    @Test
    void administrativeServiceFindsInactiveProductsWithRealTranslations() {
        ProductCreatedResponse created = productService.create(new ProductRequest(vatId, List.of(), validTranslations()));
        ProductSearchCriteria criteria = new ProductSearchCriteria(
                null, null, null, List.of(), ProductSort.NAME_ASC, 0, 20, null, null, false
        );
        var result = productService.searchAdministrative("fr", criteria, false);
        assertEquals(1, result.totalElements());
        assertEquals(created.productId(), result.products().getFirst().productId());
        assertFalse(result.products().getFirst().active());
        assertEquals(0, productService.search("fr", criteria).totalElements());
    }

    @Test
    @WithMockUser(roles = "USER")
    void administrativeServiceCannotBeCalledByUser() {
        ProductSearchCriteria criteria = new ProductSearchCriteria(
                null, null, null, List.of(), ProductSort.NAME_ASC, 0, 20, null, null, false
        );
        assertThrows(org.springframework.security.access.AccessDeniedException.class,
                () -> productService.searchAdministrative("fr", criteria, null));
    }

    // Prépare une TVA existante pour chaque test.
    @BeforeEach
    void prepareVat() {
        vatId = UUID.randomUUID();

        vatRepository.saveAndFlush(new Vat(
                vatId,
                "TVA standard",
                new BigDecimal("20.00"),
                "FR"
        ));
    }

    @Test
    void createsInactiveProductWithTranslationsAndMultipleCategories() {
        Category first = createCategory();
        Category second = createCategory();

        ProductCreatedResponse response = productService.create(
                new ProductRequest(
                        vatId,
                        List.of(first.getCategoryId(), second.getCategoryId()),
                        validTranslations()
                )
        );

        entityManager.flush();
        entityManager.clear();

        Product stored = productRepository.findById(
                response.productId()
        ).orElseThrow();

        assertEquals(vatId, stored.getVatId());
        assertFalse(stored.isActive());
        assertNull(stored.getDeletedAt());

        assertTranslation(response.productId(), FRENCH_ID, "Bougie", "Cire végétale");
        assertTranslation(response.productId(), ENGLISH_ID, "Candle", "Plant-based wax");
        assertTranslation(response.productId(), SPANISH_ID, "Vela", "Cera vegetal");
        assertTranslation(response.productId(), ITALIAN_ID, "Candela", "Cera vegetale");

        Long translationCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM product_translations WHERE product_id = ?",
                Long.class,
                response.productId()
        );

        assertEquals(4L, translationCount.longValue());

        Set<UUID> categoryIds = new HashSet<>();

        for (var association : productCategoryRepository
                .findAllByIdProductId(response.productId())) {
            categoryIds.add(association.getId().getCategoryId());
        }

        assertEquals(
                Set.of(first.getCategoryId(), second.getCategoryId()),
                categoryIds
        );
    }

    @Test
    void createsProductWithoutCategoryOrDescription() {
        List<ProductTranslationRequest> translations = new ArrayList<>();

        for (ProductTranslationRequest translation : validTranslations()) {
            translations.add(new ProductTranslationRequest(
                    translation.languageId(),
                    translation.name(),
                    null
            ));
        }

        ProductCreatedResponse response = productService.create(
                new ProductRequest(vatId, List.of(), translations)
        );

        entityManager.flush();
        entityManager.clear();

        assertTrue(productRepository.existsById(response.productId()));
        assertTrue(productCategoryRepository
                .findAllByIdProductId(response.productId()).isEmpty());

        assertTranslation(response.productId(), FRENCH_ID, "Bougie", null);
    }

    @Test
    void acceptsInactiveCategory() {
        Category category = createCategory();
        category.setActive(false);

        ProductCreatedResponse response = productService.create(
                new ProductRequest(
                        vatId,
                        List.of(category.getCategoryId()),
                        validTranslations()
                )
        );

        entityManager.flush();
        entityManager.clear();

        assertEquals(
                1,
                productCategoryRepository
                        .findAllByIdProductId(response.productId()).size()
        );
    }

    @Test
    void rejectsUnknownVat() {
        assertRejectedWithoutSaving(new ProductRequest(
                UUID.randomUUID(),
                List.of(),
                validTranslations()
        ));
    }

    @Test
    void rejectsUnknownCategory() {
        assertRejectedWithoutSaving(new ProductRequest(
                vatId,
                List.of(UUID.randomUUID()),
                validTranslations()
        ));
    }

    @Test
    void rejectsDeletedCategory() {
        Category category = createCategory();
        category.setActive(false);
        category.setDeletedAt(Instant.now());

        entityManager.flush();

        assertRejectedWithoutSaving(new ProductRequest(
                vatId,
                List.of(category.getCategoryId()),
                validTranslations()
        ));
    }

    @Test
    void rejectsDuplicateCategory() {
        Category category = createCategory();

        assertRejectedWithoutSaving(new ProductRequest(
                vatId,
                List.of(category.getCategoryId(), category.getCategoryId()),
                validTranslations()
        ));
    }

    @Test
    void rejectsMissingTranslation() {
        List<ProductTranslationRequest> translations =
                new ArrayList<>(validTranslations());

        translations.remove(translations.size() - 1);

        assertRejectedWithoutSaving(new ProductRequest(
                vatId,
                List.of(),
                translations
        ));
    }

    @Test
    void rejectsDuplicateLanguage() {
        List<ProductTranslationRequest> translations =
                new ArrayList<>(validTranslations());

        translations.set(3, new ProductTranslationRequest(
                FRENCH_ID,
                "Autre bougie",
                null
        ));

        assertRejectedWithoutSaving(new ProductRequest(
                vatId,
                List.of(),
                translations
        ));
    }

    @Test
    void rejectsUnknownLanguage() {
        List<ProductTranslationRequest> translations =
                new ArrayList<>(validTranslations());

        translations.set(3, new ProductTranslationRequest(
                UUID.randomUUID(),
                "Unknown",
                null
        ));

        assertRejectedWithoutSaving(new ProductRequest(
                vatId,
                List.of(),
                translations
        ));
    }

    @Test
    void requiresTranslationForNewLanguage() {
        insertGermanLanguage();

        assertRejectedWithoutSaving(new ProductRequest(
                vatId,
                List.of(),
                validTranslations()
        ));
    }

    @Test
    void acceptsTranslationForNewLanguage() {
        UUID germanId = insertGermanLanguage();

        List<ProductTranslationRequest> translations =
                new ArrayList<>(validTranslations());

        translations.add(new ProductTranslationRequest(
                germanId,
                "Kerze",
                "Pflanzenwachs"
        ));

        ProductCreatedResponse response = productService.create(
                new ProductRequest(vatId, List.of(), translations)
        );

        entityManager.flush();
        entityManager.clear();

        assertTranslation(
                response.productId(),
                germanId,
                "Kerze",
                "Pflanzenwachs"
        );

        Long translationCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM product_translations WHERE product_id = ?",
                Long.class,
                response.productId()
        );

        assertEquals(5L, translationCount.longValue());
    }

    // Vérifie le refus et l'absence de nouvelles données dans les trois tables.
    private void assertRejectedWithoutSaving(ProductRequest request) {
        long productCount = productRepository.count();
        long translationCount = translationRepository.count();
        long associationCount = productCategoryRepository.count();

        assertThrows(
                IllegalArgumentException.class,
                () -> productService.create(request)
        );

        assertEquals(productCount, productRepository.count());
        assertEquals(translationCount, translationRepository.count());
        assertEquals(associationCount, productCategoryRepository.count());
    }

    // Prépare uniquement la catégorie nécessaire au test de l'association.
    private Category createCategory() {
        return categoryRepository.saveAndFlush(
                new Category(UUID.randomUUID())
        );
    }

    // Fournit une traduction pour chaque langue initiale.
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

    // Vérifie les valeurs relues en base pour une traduction.
    private void assertTranslation(
            UUID productId,
            UUID languageId,
            String expectedName,
            String expectedDescription
    ) {
        ProductTranslation stored = translationRepository.findById(
                new ProductTranslationId(productId, languageId)
        ).orElseThrow();

        assertEquals(expectedName, stored.getName());
        assertEquals(expectedDescription, stored.getDescription());
    }

    // Vérifie que les langues obligatoires proviennent du référentiel.
    private UUID insertGermanLanguage() {
        UUID languageId = UUID.randomUUID();

        jdbcTemplate.update(
                "INSERT INTO languages (language_id, code, name) VALUES (?, ?, ?)",
                languageId,
                "de",
                "Deutsch"
        );

        return languageId;
    }

    @Test
    void returnsProductInRequestedLanguageWithItsCategories() {
        Category first = createCategory();
        Category second = createCategory();

        ProductCreatedResponse created = productService.create(
                new ProductRequest(
                        vatId,
                        List.of(first.getCategoryId(), second.getCategoryId()),
                        validTranslations()
                )
        );

        // Prépare un produit actif pour la consultation publique.
        Product product = productRepository.findById(
                created.productId()
        ).orElseThrow();

        product.setActive(true);

        entityManager.flush();
        entityManager.clear();

        ProductResponse response = productService.findById(
                created.productId(), "it", false
        ).orElseThrow();

        assertEquals(created.productId(), response.productId());
        assertEquals(vatId, response.vatId());
        assertTrue(response.active());
        assertEquals(ITALIAN_ID, response.languageId());
        assertEquals("Candela", response.name());
        assertEquals("Cera vegetale", response.description());

        List<UUID> expectedCategoryIds = new ArrayList<>(
                List.of(first.getCategoryId(), second.getCategoryId())
        );

        expectedCategoryIds.sort(UUID::compareTo);

        assertEquals(expectedCategoryIds, response.categoryIds());
    }

    @Test
    void hidesInactiveProductUnlessExplicitlyIncluded() {
        ProductCreatedResponse created = productService.create(
                new ProductRequest(vatId, List.of(), validTranslations())
        );

        entityManager.flush();
        entityManager.clear();

        assertTrue(productService.findById(
                created.productId(), "fr", false
        ).isEmpty());

        ProductResponse response = productService.findById(
                created.productId(), "fr", true
        ).orElseThrow();

        assertFalse(response.active());
        assertEquals("Bougie", response.name());
        assertTrue(response.categoryIds().isEmpty());
    }

    @Test
    void returnsEmptyForUnknownProduct() {
        assertTrue(productService.findById(
                UUID.randomUUID(), "fr", true
        ).isEmpty());
    }

    @Test
    void hidesDeletedProductEvenWhenIncludingInactive() {
        ProductCreatedResponse created = productService.create(
                new ProductRequest(vatId, List.of(), validTranslations())
        );

        // Prépare une suppression pour tester uniquement la consultation.
        Product product = productRepository.findById(
                created.productId()
        ).orElseThrow();

        product.setDeletedAt(Instant.now());

        entityManager.flush();
        entityManager.clear();

        assertTrue(productService.findById(
                created.productId(), "fr", false
        ).isEmpty());

        assertTrue(productService.findById(
                created.productId(), "fr", true
        ).isEmpty());

        assertTrue(productRepository.existsById(created.productId()));
    }

    @Test
    void rejectsUnsupportedLanguageWhenReadingProduct() {
        ProductCreatedResponse created = productService.create(
                new ProductRequest(vatId, List.of(), validTranslations())
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> productService.findById(
                        created.productId(), "zz", true
                )
        );
    }

    @Test
    void rejectsMissingTranslationWithoutUsingAnotherLanguage() {
        ProductCreatedResponse created = productService.create(
                new ProductRequest(vatId, List.of(), validTranslations())
        );

        // Simule une anomalie : la traduction italienne obligatoire a disparu.
        translationRepository.deleteById(new ProductTranslationId(
                created.productId(), ITALIAN_ID
        ));

        entityManager.flush();
        entityManager.clear();

        assertThrows(
                IllegalStateException.class,
                () -> productService.findById(
                        created.productId(), "it", true
                )
        );
    }

    @Test
    void listsActiveProductsInRequestedLanguageWithTheirCategories() {
        Category category = createCategory();

        ProductCreatedResponse created = productService.create(
                new ProductRequest(
                        vatId,
                        List.of(category.getCategoryId()),
                        validTranslations()
                )
        );

        Product product = productRepository.findById(
                created.productId()
        ).orElseThrow();

        product.setActive(true);

        entityManager.flush();
        entityManager.clear();

        List<ProductResponse> responses = searchProducts("es");

        assertEquals(1, responses.size());

        ProductResponse response = responses.get(0);

        assertEquals(created.productId(), response.productId());
        assertEquals(vatId, response.vatId());
        assertTrue(response.active());
        assertEquals(SPANISH_ID, response.languageId());
        assertEquals("Vela", response.name());
        assertEquals("Cera vegetal", response.description());
        assertEquals(List.of(category.getCategoryId()), response.categoryIds());
    }

    @Test
    void excludesInactiveProductsFromSearch() {
        ProductCreatedResponse active = productService.create(
                new ProductRequest(vatId, List.of(), validTranslations())
        );

        productService.create(
                new ProductRequest(vatId, List.of(), validTranslations())
        );

        productService.setActive(active.productId(), true);

        entityManager.flush();
        entityManager.clear();

        List<ProductResponse> responses = searchProducts("fr");

        assertEquals(1, responses.size());
        assertEquals(active.productId(), responses.get(0).productId());
        assertTrue(responses.get(0).active());
    }

    @Test
    void neverListsDeletedProducts() {
        ProductCreatedResponse deleted = productService.create(
                new ProductRequest(vatId, List.of(), validTranslations())
        );

        Product product = productRepository.findById(
                deleted.productId()
        ).orElseThrow();

        product.setDeletedAt(Instant.now());

        entityManager.flush();
        entityManager.clear();

        assertTrue(searchProducts("fr").isEmpty());
        assertTrue(productRepository.existsById(deleted.productId()));
    }

    @Test
    void returnsEmptyListWhenThereAreNoProducts() {
        assertTrue(searchProducts("fr").isEmpty());
    }

    @Test
    void rejectsUnsupportedLanguageWhenListingProducts() {
        assertThrows(
                IllegalArgumentException.class,
                () -> searchProducts("zz")
        );
    }

    @Test
    void excludesProductsWithoutTranslationInSelectedLanguage() {
        ProductCreatedResponse created = productService.create(
                new ProductRequest(vatId, List.of(), validTranslations())
        );
        productService.setActive(created.productId(), true);

        translationRepository.deleteById(new ProductTranslationId(
                created.productId(), ITALIAN_ID
        ));

        entityManager.flush();
        entityManager.clear();

        assertTrue(searchProducts("it").isEmpty());
        assertEquals(1, searchProducts("fr").size());
    }

    @Test
    void updatesOneTranslationWithoutChangingOtherLanguages() {
        Category category = createCategory();

        ProductCreatedResponse created = productService.create(
                new ProductRequest(
                        vatId,
                        List.of(category.getCategoryId()),
                        validTranslations()
                )
        );

        ProductResponse response = productService.updateTranslation(
                created.productId(),
                new ProductTranslationRequest(
                        ITALIAN_ID,
                        "Candela profumata",
                        "Cera vegetale profumata"
                )
        ).orElseThrow();

        entityManager.flush();
        entityManager.clear();

        assertEquals(created.productId(), response.productId());
        assertEquals(ITALIAN_ID, response.languageId());
        assertEquals("Candela profumata", response.name());
        assertEquals("Cera vegetale profumata", response.description());

        // La modification reste possible sur un produit inactif.
        assertFalse(response.active());
        assertEquals(vatId, response.vatId());
        assertEquals(List.of(category.getCategoryId()), response.categoryIds());

        assertTranslation(created.productId(), FRENCH_ID, "Bougie", "Cire végétale");
        assertTranslation(created.productId(), ENGLISH_ID, "Candle", "Plant-based wax");
        assertTranslation(created.productId(), SPANISH_ID, "Vela", "Cera vegetal");
        assertTranslation(
                created.productId(),
                ITALIAN_ID,
                "Candela profumata",
                "Cera vegetale profumata"
        );

        Long translationCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM product_translations WHERE product_id = ?",
                Long.class,
                created.productId()
        );

        assertEquals(4L, translationCount.longValue());
    }

    @Test
    void removesDescriptionWhenNullIsProvided() {
        ProductCreatedResponse created = productService.create(
                new ProductRequest(vatId, List.of(), validTranslations())
        );

        ProductResponse response = productService.updateTranslation(
                created.productId(),
                new ProductTranslationRequest(FRENCH_ID, "Bougie", null)
        ).orElseThrow();

        entityManager.flush();
        entityManager.clear();

        assertNull(response.description());
        assertTranslation(created.productId(), FRENCH_ID, "Bougie", null);
        assertTranslation(created.productId(), ENGLISH_ID, "Candle", "Plant-based wax");
    }

    @Test
    void returnsEmptyWhenUpdatingUnknownProduct() {
        assertTrue(productService.updateTranslation(
                UUID.randomUUID(),
                new ProductTranslationRequest(FRENCH_ID, "Bougie", null)
        ).isEmpty());
    }

    @Test
    void refusesTranslationUpdateForDeletedProduct() {
        ProductCreatedResponse created = productService.create(
                new ProductRequest(vatId, List.of(), validTranslations())
        );

        Product product = productRepository.findById(
                created.productId()
        ).orElseThrow();

        product.setDeletedAt(Instant.now());

        entityManager.flush();
        entityManager.clear();

        assertTrue(productService.updateTranslation(
                created.productId(),
                new ProductTranslationRequest(FRENCH_ID, "Autre nom", null)
        ).isEmpty());

        assertTranslation(created.productId(), FRENCH_ID, "Bougie", "Cire végétale");
    }

    @Test
    void rejectsUnknownLanguageWhenUpdatingProductTranslation() {
        ProductCreatedResponse created = productService.create(
                new ProductRequest(vatId, List.of(), validTranslations())
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> productService.updateTranslation(
                        created.productId(),
                        new ProductTranslationRequest(
                                UUID.randomUUID(), "Unknown", null
                        )
                )
        );
    }

    @Test
    void rejectsUpdateWhenRequiredProductTranslationIsMissing() {
        ProductCreatedResponse created = productService.create(
                new ProductRequest(vatId, List.of(), validTranslations())
        );

        translationRepository.deleteById(new ProductTranslationId(
                created.productId(), ITALIAN_ID
        ));

        entityManager.flush();
        entityManager.clear();

        assertThrows(
                IllegalStateException.class,
                () -> productService.updateTranslation(
                        created.productId(),
                        new ProductTranslationRequest(
                                ITALIAN_ID, "Candela", null
                        )
                )
        );
    }

    @Test
    void updatesVatWithoutChangingCategoriesOrTranslations() {
        Category category = createCategory();

        ProductCreatedResponse created = productService.create(
                new ProductRequest(
                        vatId,
                        List.of(category.getCategoryId()),
                        validTranslations()
                )
        );

        UUID newVatId = UUID.randomUUID();

        vatRepository.saveAndFlush(new Vat(
                newVatId,
                "TVA réduite",
                new BigDecimal("5.50"),
                "FR"
        ));

        assertTrue(productService.updateVat(
                created.productId(),
                new ProductVatUpdateRequest(newVatId)
        ));

        entityManager.flush();
        entityManager.clear();

        ProductResponse response = productService.findById(
                created.productId(), "fr", true
        ).orElseThrow();

        assertEquals(newVatId, response.vatId());
        assertEquals(List.of(category.getCategoryId()), response.categoryIds());
        assertFalse(response.active());

        assertTranslation(created.productId(), FRENCH_ID, "Bougie", "Cire végétale");
        assertTranslation(created.productId(), ENGLISH_ID, "Candle", "Plant-based wax");
    }

    @Test
    void rejectsUnknownVatWithoutChangingProduct() {
        ProductCreatedResponse created = productService.create(
                new ProductRequest(vatId, List.of(), validTranslations())
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> productService.updateVat(
                        created.productId(),
                        new ProductVatUpdateRequest(UUID.randomUUID())
                )
        );

        assertEquals(
                vatId,
                productRepository.findById(created.productId())
                        .orElseThrow().getVatId()
        );
    }

    @Test
    void replacesCategoriesWithoutChangingVatOrTranslations() {
        Category removed = createCategory();
        Category kept = createCategory();
        Category added = createCategory();

        // Une catégorie désactivée reste associable.
        added.setActive(false);

        ProductCreatedResponse created = productService.create(
                new ProductRequest(
                        vatId,
                        List.of(removed.getCategoryId(), kept.getCategoryId()),
                        validTranslations()
                )
        );

        entityManager.flush();
        entityManager.clear();

        assertTrue(productService.updateCategories(
                created.productId(),
                new ProductCategoriesUpdateRequest(
                        List.of(kept.getCategoryId(), added.getCategoryId())
                )
        ));

        entityManager.flush();
        entityManager.clear();

        ProductResponse response = productService.findById(
                created.productId(), "fr", true
        ).orElseThrow();

        assertEquals(
                Set.of(kept.getCategoryId(), added.getCategoryId()),
                new HashSet<>(response.categoryIds())
        );

        assertEquals(2, response.categoryIds().size());
        assertEquals(vatId, response.vatId());
        assertFalse(response.active());

        assertTranslation(created.productId(), FRENCH_ID, "Bougie", "Cire végétale");
        assertTranslation(created.productId(), ENGLISH_ID, "Candle", "Plant-based wax");

        // Retirer une association ne supprime pas la catégorie.
        assertTrue(categoryRepository.existsById(removed.getCategoryId()));
    }

    @Test
    void removesAllCategoriesWithoutDeletingProduct() {
        Category category = createCategory();

        ProductCreatedResponse created = productService.create(
                new ProductRequest(
                        vatId,
                        List.of(category.getCategoryId()),
                        validTranslations()
                )
        );

        assertTrue(productService.updateCategories(
                created.productId(),
                new ProductCategoriesUpdateRequest(List.of())
        ));

        entityManager.flush();
        entityManager.clear();

        ProductResponse response = productService.findById(
                created.productId(), "fr", true
        ).orElseThrow();

        assertTrue(response.categoryIds().isEmpty());
        assertEquals(vatId, response.vatId());
        assertTrue(categoryRepository.existsById(category.getCategoryId()));
    }

    @Test
    void rejectsUnknownCategoryWithoutRemovingExistingAssociation() {
        assertCategoryUpdateRejected(List.of(UUID.randomUUID()));
    }

    @Test
    void rejectsDuplicateCategoriesWithoutRemovingExistingAssociation() {
        Category category = createCategory();

        assertCategoryUpdateRejected(
                List.of(category.getCategoryId(), category.getCategoryId())
        );
    }

    @Test
    void rejectsDeletedCategoryWithoutRemovingExistingAssociation() {
        Category category = createCategory();
        category.setActive(false);
        category.setDeletedAt(Instant.now());

        entityManager.flush();

        assertCategoryUpdateRejected(List.of(category.getCategoryId()));
    }

    @Test
    void returnsFalseWhenUpdatingUnknownProductReferences() {
        UUID unknownId = UUID.randomUUID();

        assertFalse(productService.updateVat(
                unknownId,
                new ProductVatUpdateRequest(vatId)
        ));

        assertFalse(productService.updateCategories(
                unknownId,
                new ProductCategoriesUpdateRequest(List.of())
        ));
    }

    @Test
    void refusesReferenceUpdatesForDeletedProduct() {
        Category category = createCategory();

        ProductCreatedResponse created = productService.create(
                new ProductRequest(
                        vatId,
                        List.of(category.getCategoryId()),
                        validTranslations()
                )
        );

        Product product = productRepository.findById(
                created.productId()
        ).orElseThrow();

        product.setDeletedAt(Instant.now());

        entityManager.flush();
        entityManager.clear();

        assertFalse(productService.updateVat(
                created.productId(),
                new ProductVatUpdateRequest(vatId)
        ));

        assertFalse(productService.updateCategories(
                created.productId(),
                new ProductCategoriesUpdateRequest(List.of())
        ));

        assertEquals(
                1,
                productCategoryRepository
                        .findAllByIdProductId(created.productId()).size()
        );
    }

    // Une demande invalide doit conserver les associations existantes.
    private void assertCategoryUpdateRejected(List<UUID> requestedCategoryIds) {
        Category original = createCategory();

        ProductCreatedResponse created = productService.create(
                new ProductRequest(
                        vatId,
                        List.of(original.getCategoryId()),
                        validTranslations()
                )
        );

        entityManager.flush();
        entityManager.clear();

        assertThrows(
                IllegalArgumentException.class,
                () -> productService.updateCategories(
                        created.productId(),
                        new ProductCategoriesUpdateRequest(requestedCategoryIds)
                )
        );

        var associations = productCategoryRepository
                .findAllByIdProductId(created.productId());

        assertEquals(1, associations.size());
        assertEquals(
                original.getCategoryId(),
                associations.get(0).getId().getCategoryId()
        );
    }

    @Test
    void logicallyDeletesProductAndPreservesItsData() {
        Category category = createCategory();

        ProductCreatedResponse created = productService.create(
                new ProductRequest(
                        vatId,
                        List.of(category.getCategoryId()),
                        validTranslations()
                )
        );

        // Vérifie aussi qu'un produit actif devient inactif à la suppression.
        Product product = productRepository.findById(
                created.productId()
        ).orElseThrow();

        product.setActive(true);

        entityManager.flush();
        entityManager.clear();

        assertTrue(productService.delete(created.productId()));

        entityManager.flush();
        entityManager.clear();

        Product stored = productRepository.findById(
                created.productId()
        ).orElseThrow();

        assertFalse(stored.isActive());
        assertNotNull(stored.getDeletedAt());
        assertEquals(vatId, stored.getVatId());

        // Les traductions restent disponibles en base.
        assertTranslation(created.productId(), FRENCH_ID, "Bougie", "Cire végétale");
        assertTranslation(created.productId(), ENGLISH_ID, "Candle", "Plant-based wax");
        assertTranslation(created.productId(), SPANISH_ID, "Vela", "Cera vegetal");
        assertTranslation(created.productId(), ITALIAN_ID, "Candela", "Cera vegetale");

        // L'association historique à la catégorie est conservée.
        var associations = productCategoryRepository
                .findAllByIdProductId(created.productId());

        assertEquals(1, associations.size());
        assertEquals(
                category.getCategoryId(),
                associations.get(0).getId().getCategoryId()
        );

        // Le produit disparaît des consultations, même de gestion.
        assertTrue(productService.findById(
                created.productId(), "fr", false
        ).isEmpty());

        assertTrue(productService.findById(
                created.productId(), "fr", true
        ).isEmpty());

        assertTrue(searchProducts("fr").isEmpty());
    }

    @Test
    void doesNotDeleteProductTwiceOrChangeItsDeletionDate() {
        ProductCreatedResponse created = productService.create(
                new ProductRequest(vatId, List.of(), validTranslations())
        );

        assertTrue(productService.delete(created.productId()));

        entityManager.flush();
        entityManager.clear();

        Instant deletedAt = productRepository.findById(
                created.productId()
        ).orElseThrow().getDeletedAt();

        assertFalse(productService.delete(created.productId()));

        entityManager.flush();
        entityManager.clear();

        assertEquals(
                deletedAt,
                productRepository.findById(created.productId())
                        .orElseThrow().getDeletedAt()
        );
    }

    @Test
    void returnsFalseWhenDeletingUnknownProduct() {
        assertFalse(productService.delete(UUID.randomUUID()));
    }

    @Test
    void deletingCategoryDetachesOnlyNonDeletedProducts() {
        Category removedCategory = createCategory();
        Category keptCategory = createCategory();

        List<UUID> categoryIds = List.of(
                removedCategory.getCategoryId(),
                keptCategory.getCategoryId()
        );

        ProductCreatedResponse active = productService.create(
                new ProductRequest(vatId, categoryIds, validTranslations())
        );

        ProductCreatedResponse inactive = productService.create(
                new ProductRequest(vatId, categoryIds, validTranslations())
        );

        ProductCreatedResponse deleted = productService.create(
                new ProductRequest(vatId, categoryIds, validTranslations())
        );

        productRepository.findById(active.productId())
                .orElseThrow().setActive(true);

        productService.delete(deleted.productId());

        entityManager.flush();
        entityManager.clear();

        Instant productDeletedAt = productRepository.findById(
                deleted.productId()
        ).orElseThrow().getDeletedAt();

        assertTrue(categoryService.delete(removedCategory.getCategoryId()));

        entityManager.flush();
        entityManager.clear();

        // Les produits non supprimés perdent uniquement cette catégorie.
        ProductResponse activeResponse = productService.findById(
                active.productId(), "fr", false
        ).orElseThrow();

        ProductResponse inactiveResponse = productService.findById(
                inactive.productId(), "fr", true
        ).orElseThrow();

        assertEquals(
                List.of(keptCategory.getCategoryId()),
                activeResponse.categoryIds()
        );

        assertEquals(
                List.of(keptCategory.getCategoryId()),
                inactiveResponse.categoryIds()
        );

        // Leur état et leur TVA restent inchangés.
        assertTrue(activeResponse.active());
        assertFalse(inactiveResponse.active());
        assertEquals(vatId, activeResponse.vatId());
        assertEquals(vatId, inactiveResponse.vatId());

        // Le produit supprimé conserve ses deux associations historiques.
        Set<UUID> historicalCategoryIds = new HashSet<>();

        for (var association : productCategoryRepository
                .findAllByIdProductId(deleted.productId())) {
            historicalCategoryIds.add(association.getId().getCategoryId());
        }

        assertEquals(
                Set.of(
                        removedCategory.getCategoryId(),
                        keptCategory.getCategoryId()
                ),
                historicalCategoryIds
        );

        Product storedDeletedProduct = productRepository.findById(
                deleted.productId()
        ).orElseThrow();

        assertEquals(productDeletedAt, storedDeletedProduct.getDeletedAt());

        // La catégorie supprimée reste en base, inactive et datée.
        Category storedCategory = categoryRepository.findById(
                removedCategory.getCategoryId()
        ).orElseThrow();

        assertFalse(storedCategory.isActive());
        assertNotNull(storedCategory.getDeletedAt());

        // L'autre catégorie reste disponible.
        Category kept = categoryRepository.findById(
                keptCategory.getCategoryId()
        ).orElseThrow();

        assertTrue(kept.isActive());
        assertNull(kept.getDeletedAt());

        // Aucun produit ni ses traductions ne sont effacés.
        for (UUID productId : List.of(
                active.productId(),
                inactive.productId(),
                deleted.productId()
        )) {
            assertTrue(productRepository.existsById(productId));
            assertTranslation(productId, FRENCH_ID, "Bougie", "Cire végétale");
        }
    }

    @Test
    void activatesAndDeactivatesProductWithoutLosingItsData() {
        Category category = createCategory();

        ProductCreatedResponse created = productService.create(
                new ProductRequest(
                        vatId,
                        List.of(category.getCategoryId()),
                        validTranslations()
                )
        );

        assertTrue(productService.setActive(created.productId(), true));

        entityManager.flush();
        entityManager.clear();

        ProductResponse active = productService.findById(
                created.productId(), "fr", false
        ).orElseThrow();

        assertTrue(active.active());
        assertEquals(vatId, active.vatId());
        assertEquals(List.of(category.getCategoryId()), active.categoryIds());

        assertTrue(productService.setActive(created.productId(), false));

        entityManager.flush();
        entityManager.clear();

        // La désactivation masque le produit sans le supprimer.
        assertTrue(productService.findById(
                created.productId(), "fr", false
        ).isEmpty());

        ProductResponse inactive = productService.findById(
                created.productId(), "fr", true
        ).orElseThrow();

        assertFalse(inactive.active());
        assertEquals(vatId, inactive.vatId());
        assertEquals(List.of(category.getCategoryId()), inactive.categoryIds());

        Product stored = productRepository.findById(
                created.productId()
        ).orElseThrow();

        assertNull(stored.getDeletedAt());

        assertTranslation(created.productId(), FRENCH_ID, "Bougie", "Cire végétale");
        assertTranslation(created.productId(), ENGLISH_ID, "Candle", "Plant-based wax");

        // Un retrait temporaire reste réversible.
        assertTrue(productService.setActive(created.productId(), true));

        entityManager.flush();
        entityManager.clear();

        assertTrue(productService.findById(
                created.productId(), "fr", false
        ).isPresent());
    }

    @Test
    void refusesStateChangesForDeletedProduct() {
        ProductCreatedResponse created = productService.create(
                new ProductRequest(vatId, List.of(), validTranslations())
        );

        productService.delete(created.productId());

        entityManager.flush();
        entityManager.clear();

        Instant deletedAt = productRepository.findById(
                created.productId()
        ).orElseThrow().getDeletedAt();

        assertFalse(productService.setActive(created.productId(), true));
        assertFalse(productService.setActive(created.productId(), false));

        entityManager.flush();
        entityManager.clear();

        Product stored = productRepository.findById(
                created.productId()
        ).orElseThrow();

        assertFalse(stored.isActive());
        assertEquals(deletedAt, stored.getDeletedAt());
    }

    @Test
    void returnsFalseWhenChangingStateOfUnknownProduct() {
        assertFalse(productService.setActive(UUID.randomUUID(), true));
        assertFalse(productService.setActive(UUID.randomUUID(), false));
    }

    // Consulte la première page sans filtre de prix ni de stock.
    private List<ProductResponse> searchProducts(String languageCode) {
        return productService.search(
                languageCode,
                new ProductSearchCriteria(
                        null,
                        null,
                        null,
                        List.of(),
                        ProductSort.NAME_ASC, 0, 20,
                        null,
                        null,
                        false
                )
        ).products().stream().map(item -> new ProductResponse(
                item.productId(),
                item.vatId(),
                item.categoryIds(),
                item.active(),
                item.languageId(),
                item.name(),
                item.description()
        )).toList();
    }
}
