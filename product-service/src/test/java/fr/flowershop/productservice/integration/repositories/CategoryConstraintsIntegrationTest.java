package fr.flowershop.productservice.integration.repositories;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.support.PostgresTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
@Tag("integration")
class CategoryConstraintsIntegrationTest extends PostgresTestSupport {

    private static final UUID FRENCH_ID = UUID.fromString("00000000-0000-4000-8000-000000000001");

    private static final UUID ENGLISH_ID = UUID.fromString("00000000-0000-4000-8000-000000000002");

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void createsActiveCategoryByDefault() {
        UUID categoryId = insertCategory();

        Boolean active = jdbcTemplate.queryForObject(
                "SELECT active FROM categories WHERE category_id = ?",
                Boolean.class,
                categoryId
        );

        assertEquals(Boolean.TRUE, active);
    }

    @Test
    void acceptsTranslationsInDifferentLanguages() {
        UUID categoryId = insertCategory();

        insertTranslation(categoryId, FRENCH_ID, "Plantes");
        insertTranslation(categoryId, ENGLISH_ID, "Plants");

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM category_translations WHERE category_id = ?",
                Integer.class,
                categoryId
        );

        assertEquals(2, count);
    }

    @Test
    void rejectsDuplicateLanguageForSameCategory() {
        UUID categoryId = insertCategory();

        insertTranslation(categoryId, FRENCH_ID, "Plantes");

        assertThrows(DataIntegrityViolationException.class, () ->
                insertTranslation(categoryId, FRENCH_ID, "Autre nom")
        );
    }

    @Test
    void rejectsUnknownCategory() {
        assertThrows(DataIntegrityViolationException.class, () ->
                insertTranslation(UUID.randomUUID(), FRENCH_ID, "Plantes")
        );
    }

    @Test
    void rejectsUnknownLanguage() {
        UUID categoryId = insertCategory();

        assertThrows(DataIntegrityViolationException.class, () ->
                insertTranslation(categoryId, UUID.randomUUID(), "Plantes")
        );
    }

    @Test
    void rejectsMissingName() {
        UUID categoryId = insertCategory();

        assertThrows(DataIntegrityViolationException.class, () ->
                insertTranslation(categoryId, FRENCH_ID, null)
        );
    }

    @Test
    void rejectsEmptyName() {
        UUID categoryId = insertCategory();

        assertThrows(DataIntegrityViolationException.class, () ->
                insertTranslation(categoryId, FRENCH_ID, "")
        );
    }

    @Test
    void rejectsBlankName() {
        UUID categoryId = insertCategory();

        assertThrows(DataIntegrityViolationException.class, () ->
                insertTranslation(categoryId, FRENCH_ID, "   ")
        );
    }

    // Prépare une catégorie sans préciser active pour tester le défaut SQL.
    private UUID insertCategory() {
        UUID categoryId = UUID.randomUUID();

        jdbcTemplate.update(
                "INSERT INTO categories (category_id) VALUES (?)",
                categoryId
        );

        return categoryId;
    }

    // Utilise SQL directement pour vérifier les contraintes de PostgreSQL.
    private void insertTranslation(
            UUID categoryId,
            UUID languageId,
            String name
    ) {
        jdbcTemplate.update(
                """
                INSERT INTO category_translations (category_id, language_id, name)
                VALUES (?, ?, ?)
                """,
                categoryId,
                languageId,
                name
        );
    }
}