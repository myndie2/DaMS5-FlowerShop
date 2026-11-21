package fr.flowershop.productservice.integration.services;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.services.CategoryService;
import fr.flowershop.productservice.dto.CategoryCreatedResponse;
import fr.flowershop.productservice.dto.CategoryRequest;
import fr.flowershop.productservice.dto.CategoryTranslationRequest;
import fr.flowershop.productservice.dto.CategoryResponse;
import fr.flowershop.productservice.models.Category;
import fr.flowershop.productservice.models.CategoryTranslation;
import fr.flowershop.productservice.models.CategoryTranslationId;
import fr.flowershop.productservice.repositories.CategoryRepository;
import fr.flowershop.productservice.repositories.CategoryTranslationRepository;
import fr.flowershop.productservice.support.PostgresTestSupport;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;

import java.util.List;
import java.util.UUID;
import java.util.ArrayList;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
@WithMockUser(roles = "ADMIN")
@Tag("integration")
class CategoryServiceIntegrationTest extends PostgresTestSupport {

    private static final UUID FRENCH_ID = UUID.fromString("00000000-0000-4000-8000-000000000001");

    private static final UUID ENGLISH_ID = UUID.fromString("00000000-0000-4000-8000-000000000002");

    private static final UUID SPANISH_ID = UUID.fromString("00000000-0000-4000-8000-000000000003");

    private static final UUID ITALIAN_ID = UUID.fromString("00000000-0000-4000-8000-000000000004");

    @Autowired
    private CategoryService categoryService;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private CategoryTranslationRepository translationRepository;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void createsActiveCategoryWithAllTranslations() {
        CategoryCreatedResponse response = categoryService.create(
                new CategoryRequest(validTranslations())
        );

        entityManager.flush();
        entityManager.clear();

        Category category = categoryRepository.findById(
                response.categoryId()
        ).orElseThrow();

        assertTrue(category.isActive());

        assertEquals(4, translationRepository.findAllByIdCategoryId(response.categoryId()).size());

        assertTranslation(response.categoryId(), FRENCH_ID, "Plantes");
        assertTranslation(response.categoryId(), ENGLISH_ID, "Plants");
        assertTranslation(response.categoryId(), SPANISH_ID, "Plantas");
        assertTranslation(response.categoryId(), ITALIAN_ID, "Piante");
    }

    @Test
    void rejectsMissingTranslation() {
        CategoryRequest request = new CategoryRequest(List.of(
                new CategoryTranslationRequest(FRENCH_ID, "Plantes"),
                new CategoryTranslationRequest(ENGLISH_ID, "Plants"),
                new CategoryTranslationRequest(SPANISH_ID, "Plantas")
        ));

        assertThrows(
                IllegalArgumentException.class,
                () -> categoryService.create(request)
        );
    }

    @Test
    void rejectsDuplicateLanguage() {
        // Quatre traductions, mais deux françaises et aucune italienne.
        CategoryRequest request = new CategoryRequest(List.of(
                new CategoryTranslationRequest(FRENCH_ID, "Plantes"),
                new CategoryTranslationRequest(ENGLISH_ID, "Plants"),
                new CategoryTranslationRequest(SPANISH_ID, "Plantas"),
                new CategoryTranslationRequest(FRENCH_ID, "Autre nom")
        ));

        assertThrows(
                IllegalArgumentException.class,
                () -> categoryService.create(request)
        );
    }

    @Test
    void rejectsUnknownLanguage() {
        // Une langue inconnue ne peut pas remplacer une langue obligatoire.
        CategoryRequest request = new CategoryRequest(List.of(
                new CategoryTranslationRequest(FRENCH_ID, "Plantes"),
                new CategoryTranslationRequest(ENGLISH_ID, "Plants"),
                new CategoryTranslationRequest(SPANISH_ID, "Plantas"),
                new CategoryTranslationRequest(UUID.randomUUID(), "Piante")
        ));

        assertThrows(
                IllegalArgumentException.class,
                () -> categoryService.create(request)
        );
    }

    private List<CategoryTranslationRequest> validTranslations() {
        return List.of(
                new CategoryTranslationRequest(FRENCH_ID, "Plantes"),
                new CategoryTranslationRequest(ENGLISH_ID, "Plants"),
                new CategoryTranslationRequest(SPANISH_ID, "Plantas"),
                new CategoryTranslationRequest(ITALIAN_ID, "Piante")
        );
    }

    // Vérifie le nom enregistré pour une catégorie et une langue précises.
    private void assertTranslation(
            UUID categoryId,
            UUID languageId,
            String expectedName
    ) {
        CategoryTranslation translation = translationRepository.findById(
                new CategoryTranslationId(categoryId, languageId)
        ).orElseThrow();

        assertEquals(expectedName, translation.getName());
    }

    @Test
    void returnsCategoryInRequestedLanguage() {
        CategoryCreatedResponse created = categoryService.create(
                new CategoryRequest(validTranslations())
        );

        CategoryResponse response = categoryService.findById(
                created.categoryId(), "it", false
        ).orElseThrow();

        assertEquals(created.categoryId(), response.categoryId());
        assertTrue(response.active());
        assertEquals(ITALIAN_ID, response.languageId());
        assertEquals("Piante", response.name());
    }

    @Test
    void returnsEmptyForUnknownCategory() {
        assertTrue(categoryService.findById(
                UUID.randomUUID(), "fr", false
        ).isEmpty());
    }

    @Test
    void rejectsUnsupportedLanguage() {
        CategoryCreatedResponse created = categoryService.create(
                new CategoryRequest(validTranslations())
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> categoryService.findById(
                        created.categoryId(), "zz", false
                )
        );
    }

    @Test
    void hidesInactiveCategoryUnlessExplicitlyIncluded() {
        CategoryCreatedResponse created = categoryService.create(
                new CategoryRequest(validTranslations())
        );

        // Prépare une catégorie inactive pour tester sa consultation.
        Category category = categoryRepository.findById(
                created.categoryId()
        ).orElseThrow();

        category.setActive(false);

        entityManager.flush();
        entityManager.clear();

        assertTrue(categoryService.findById(
                created.categoryId(), "fr", false
        ).isEmpty());

        CategoryResponse response = categoryService.findById(
                created.categoryId(), "fr", true
        ).orElseThrow();

        assertFalse(response.active());
        assertEquals("Plantes", response.name());
    }

    @Test
    void listsCategoriesInRequestedLanguage() {
        CategoryCreatedResponse created = categoryService.create(
                new CategoryRequest(validTranslations())
        );

        List<CategoryResponse> responses = categoryService.findAll("es", false);

        assertEquals(1, responses.size());

        CategoryResponse response = responses.get(0);

        assertEquals(created.categoryId(), response.categoryId());
        assertTrue(response.active());
        assertEquals(SPANISH_ID, response.languageId());
        assertEquals("Plantas", response.name());
    }

    @Test
    void listsInactiveCategoriesOnlyWhenRequested() {
        CategoryCreatedResponse active = categoryService.create(
                new CategoryRequest(validTranslations())
        );

        CategoryCreatedResponse inactive = categoryService.create(
                new CategoryRequest(validTranslations())
        );

        // Prépare une catégorie inactive.
        Category category = categoryRepository.findById(
                inactive.categoryId()
        ).orElseThrow();

        category.setActive(false);

        entityManager.flush();
        entityManager.clear();

        List<CategoryResponse> storefront = categoryService.findAll("fr", false);

        assertEquals(1, storefront.size());
        assertEquals(active.categoryId(), storefront.get(0).categoryId());

        List<CategoryResponse> management = categoryService.findAll("fr", true);

        assertEquals(2, management.size());

        CategoryResponse inactiveResponse = findResponse(
                management, inactive.categoryId()
        );

        assertFalse(inactiveResponse.active());
        assertEquals("Plantes", inactiveResponse.name());
    }

    @Test
    void rejectsUnsupportedLanguageWhenListingCategories() {
        assertThrows(
                IllegalArgumentException.class,
                () -> categoryService.findAll("zz", false)
        );
    }

    @Test
    void rejectsMissingTranslationWhenListingCategories() {
        CategoryCreatedResponse created = categoryService.create(
                new CategoryRequest(validTranslations())
        );

        // Simule une anomalie : le nom italien obligatoire a disparu.
        translationRepository.deleteById(new CategoryTranslationId(
                created.categoryId(), ITALIAN_ID
        ));

        entityManager.flush();
        entityManager.clear();

        assertThrows(
                IllegalStateException.class,
                () -> categoryService.findAll("it", false)
        );
    }

    // Recherche une catégorie précise dans la réponse, sans dépendre de son ordre.
    private CategoryResponse findResponse(
            List<CategoryResponse> responses,
            UUID categoryId
    ) {
        for (CategoryResponse response : responses) {
            if (response.categoryId().equals(categoryId)) {
                return response;
            }
        }

        throw new AssertionError("Missing category " + categoryId);
    }

    @Test
    void updatesOneTranslationWithoutChangingOtherLanguages() {
        CategoryCreatedResponse created = categoryService.create(
                new CategoryRequest(validTranslations())
        );

        CategoryResponse response = categoryService.updateTranslation(
                created.categoryId(),
                new CategoryTranslationRequest(ITALIAN_ID, "Piante da interno")
        ).orElseThrow();

        entityManager.flush();
        entityManager.clear();

        assertEquals(created.categoryId(), response.categoryId());
        assertEquals(ITALIAN_ID, response.languageId());
        assertEquals("Piante da interno", response.name());

        // Seul le nom italien doit avoir changé.
        assertTranslation(created.categoryId(), FRENCH_ID, "Plantes");
        assertTranslation(created.categoryId(), ENGLISH_ID, "Plants");
        assertTranslation(created.categoryId(), SPANISH_ID, "Plantas");
        assertTranslation(created.categoryId(), ITALIAN_ID, "Piante da interno");

        // La modification ne doit pas créer de traduction supplémentaire.
        assertEquals(4, translationRepository.findAllByIdCategoryId(created.categoryId()).size());
    }

    @Test
    void returnsEmptyWhenUpdatingUnknownCategory() {
        assertTrue(categoryService.updateTranslation(
                UUID.randomUUID(),
                new CategoryTranslationRequest(ITALIAN_ID, "Piante")
        ).isEmpty());
    }

    @Test
    void rejectsUnknownLanguageWhenUpdatingTranslation() {
        CategoryCreatedResponse created = categoryService.create(
                new CategoryRequest(validTranslations())
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> categoryService.updateTranslation(
                        created.categoryId(),
                        new CategoryTranslationRequest(UUID.randomUUID(), "Name")
                )
        );
    }

    @Test
    void rejectsUpdateWhenRequiredTranslationIsMissing() {
        CategoryCreatedResponse created = categoryService.create(
                new CategoryRequest(validTranslations())
        );

        // Simule une anomalie dans les données existantes.
        translationRepository.deleteById(new CategoryTranslationId(
                created.categoryId(), ITALIAN_ID
        ));

        entityManager.flush();
        entityManager.clear();

        assertThrows(
                IllegalStateException.class,
                () -> categoryService.updateTranslation(
                        created.categoryId(),
                        new CategoryTranslationRequest(ITALIAN_ID, "Piante")
                )
        );
    }

    @Test
    void deactivatesCategoryWithoutDeletingTranslations() {
        CategoryCreatedResponse created = categoryService.create(
                new CategoryRequest(validTranslations())
        );

        boolean updated = categoryService.setActive(
                created.categoryId(), false
        );

        entityManager.flush();
        entityManager.clear();

        Category stored = categoryRepository.findById(
                created.categoryId()
        ).orElseThrow();

        assertTrue(updated);
        assertFalse(stored.isActive());

        assertTranslation(created.categoryId(), FRENCH_ID, "Plantes");
        assertTranslation(created.categoryId(), ENGLISH_ID, "Plants");
        assertTranslation(created.categoryId(), SPANISH_ID, "Plantas");
        assertTranslation(created.categoryId(), ITALIAN_ID, "Piante");

        // La catégorie disparaît de la boutique, mais reste gérable.
        assertTrue(categoryService.findById(created.categoryId(), "fr", false).isEmpty());

        assertTrue(categoryService.findById(created.categoryId(), "fr", true).isPresent());
    }

    @Test
    void reactivatesCategory() {
        CategoryCreatedResponse created = categoryService.create(
                new CategoryRequest(validTranslations())
        );

        categoryService.setActive(created.categoryId(), false);

        entityManager.flush();
        entityManager.clear();

        boolean updated = categoryService.setActive(
                created.categoryId(), true
        );

        entityManager.flush();
        entityManager.clear();

        Category stored = categoryRepository.findById(
                created.categoryId()
        ).orElseThrow();

        assertTrue(updated);
        assertTrue(stored.isActive());

        assertTrue(categoryService.findById(
                created.categoryId(), "fr", false
        ).isPresent());
    }

    @Test
    void returnsFalseWhenChangingStateOfUnknownCategory() {
        assertFalse(categoryService.setActive(UUID.randomUUID(), false));
    }

    @Test
    void requiresTranslationForNewLanguageAddedToReferenceData() {
        insertTestLanguage("de", "Deutsch");

        // Les quatre traductions initiales ne suffisent plus.
        assertThrows(
                IllegalArgumentException.class,
                () -> categoryService.create(
                        new CategoryRequest(validTranslations())
                )
        );
    }

    @Test
    void acceptsCreationWithTranslationForNewLanguage() {
        UUID germanId = insertTestLanguage("de", "Deutsch");

        List<CategoryTranslationRequest> translations = new ArrayList<>(validTranslations());

        translations.add(
                new CategoryTranslationRequest(germanId, "Pflanzen")
        );

        CategoryCreatedResponse created = categoryService.create(
                new CategoryRequest(translations)
        );

        entityManager.flush();
        entityManager.clear();

        assertEquals(5, translationRepository.findAllByIdCategoryId(created.categoryId()).size());

        assertTranslation(created.categoryId(), germanId, "Pflanzen");
    }

    // Ajoute une langue dans la base temporaire du test.
    private UUID insertTestLanguage(String code, String name) {
        UUID languageId = UUID.randomUUID();

        jdbcTemplate.update(
                "INSERT INTO languages (language_id, code, name) VALUES (?, ?, ?)",
                languageId,
                code,
                name
        );

        return languageId;
    }

    @Test
    void logicallyDeletesCategoryAndPreservesItsTranslations() {
        CategoryCreatedResponse toDelete = categoryService.create(
                new CategoryRequest(validTranslations())
        );

        CategoryCreatedResponse toKeep = categoryService.create(
                new CategoryRequest(validTranslations())
        );

        entityManager.flush();
        entityManager.clear();

        boolean deleted = categoryService.delete(toDelete.categoryId());

        entityManager.flush();
        entityManager.clear();

        assertTrue(deleted);

        // La catégorie reste en base avec sa date de suppression.
        Category stored = categoryRepository.findById(toDelete.categoryId()).orElseThrow();

        assertFalse(stored.isActive());
        assertNotNull(stored.getDeletedAt());

        // Toutes ses traductions restent présentes.
        assertTranslation(toDelete.categoryId(), FRENCH_ID, "Plantes");
        assertTranslation(toDelete.categoryId(), ENGLISH_ID, "Plants");
        assertTranslation(toDelete.categoryId(), SPANISH_ID, "Plantas");
        assertTranslation(toDelete.categoryId(), ITALIAN_ID, "Piante");

        // Elle n'est plus consultable, même en incluant les inactives.
        assertTrue(categoryService.findById(toDelete.categoryId(), "fr", false).isEmpty());

        assertTrue(categoryService.findById(toDelete.categoryId(), "fr", true).isEmpty());

        // Les listes ne retournent que l'autre catégorie.
        List<CategoryResponse> storefront = categoryService.findAll("fr", false);
        List<CategoryResponse> management = categoryService.findAll("fr", true);

        assertEquals(1, storefront.size());
        assertEquals(toKeep.categoryId(), storefront.get(0).categoryId());

        assertEquals(1, management.size());
        assertEquals(toKeep.categoryId(), management.get(0).categoryId());

        Category kept = categoryRepository.findById(
                toKeep.categoryId()
        ).orElseThrow();

        assertTrue(kept.isActive());
        assertNull(kept.getDeletedAt());
    }

    @Test
    void refusesChangesToDeletedCategory() {
        CategoryCreatedResponse created = categoryService.create(
                new CategoryRequest(validTranslations())
        );

        categoryService.delete(created.categoryId());

        entityManager.flush();
        entityManager.clear();

        // Aucune réactivation ni correction après suppression.
        assertFalse(categoryService.setActive(created.categoryId(), true));

        assertTrue(categoryService.updateTranslation(
                created.categoryId(),
                new CategoryTranslationRequest(FRENCH_ID, "Nouveau nom")
        ).isEmpty());

        // Une deuxième suppression ne retrouve plus de catégorie disponible.
        assertFalse(categoryService.delete(created.categoryId()));
    }

    @Test
    void returnsFalseWhenDeletingUnknownCategory() {
        assertFalse(categoryService.delete(UUID.randomUUID()));
    }
}