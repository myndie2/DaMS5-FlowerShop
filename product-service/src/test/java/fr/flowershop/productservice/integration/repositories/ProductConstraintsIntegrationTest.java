package fr.flowershop.productservice.integration.repositories;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.support.PostgresTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
class ProductConstraintsIntegrationTest extends PostgresTestSupport {

    private static final UUID FRENCH_ID =
            UUID.fromString("00000000-0000-4000-8000-000000000001");

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private UUID vatId;
    private UUID productId;
    private UUID categoryId;

    // Prépare les références nécessaires aux tests des contraintes.
    @BeforeEach
    void prepareData() {
        vatId = UUID.randomUUID();
        productId = UUID.randomUUID();
        categoryId = UUID.randomUUID();

        jdbcTemplate.update(
                """
                INSERT INTO vats (vat_id, label, rate, country)
                VALUES (?, 'TVA standard', 20.00, 'FR')
                """,
                vatId
        );

        jdbcTemplate.update(
                "INSERT INTO products (product_id, vat_id) VALUES (?, ?)",
                productId,
                vatId
        );

        jdbcTemplate.update(
                "INSERT INTO categories (category_id) VALUES (?)",
                categoryId
        );
    }

    @Test
    void createsInactiveAndNonDeletedProductByDefault() {
        Boolean active = jdbcTemplate.queryForObject(
                "SELECT active FROM products WHERE product_id = ?",
                Boolean.class,
                productId
        );

        Long nonDeletedCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*) FROM products
                WHERE product_id = ? AND deleted_at IS NULL
                """,
                Long.class,
                productId
        );

        assertEquals(Boolean.FALSE, active);
        assertEquals(1L, nonDeletedCount.longValue());
    }

    @Test
    void rejectsUnknownVat() {
        assertThrows(
                DataIntegrityViolationException.class,
                () -> jdbcTemplate.update(
                        "INSERT INTO products (product_id, vat_id) VALUES (?, ?)",
                        UUID.randomUUID(),
                        UUID.randomUUID()
                )
        );
    }

    @Test
    void rejectsActiveProductWithDeletionDate() {
        assertThrows(
                DataIntegrityViolationException.class,
                () -> jdbcTemplate.update(
                        """
                        UPDATE products
                        SET active = TRUE, deleted_at = CURRENT_TIMESTAMP
                        WHERE product_id = ?
                        """,
                        productId
                )
        );
    }

    @Test
    void rejectsDuplicateTranslationForSameProductAndLanguage() {
        insertTranslation(productId, FRENCH_ID, "Bougie");

        assertThrows(
                DataIntegrityViolationException.class,
                () -> insertTranslation(productId, FRENCH_ID, "Autre bougie")
        );
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void rejectsEmptyOrBlankTranslationName(String name) {
        assertThrows(
                DataIntegrityViolationException.class,
                () -> insertTranslation(productId, FRENCH_ID, name)
        );
    }

    @Test
    void rejectsTranslationForUnknownLanguage() {
        assertThrows(
                DataIntegrityViolationException.class,
                () -> insertTranslation(
                        productId, UUID.randomUUID(), "Bougie"
                )
        );
    }

    @Test
    void rejectsTranslationForUnknownProduct() {
        assertThrows(
                DataIntegrityViolationException.class,
                () -> insertTranslation(
                        UUID.randomUUID(), FRENCH_ID, "Bougie"
                )
        );
    }

    @Test
    void rejectsDuplicateProductCategoryAssociation() {
        insertAssociation(productId, categoryId);

        assertThrows(
                DataIntegrityViolationException.class,
                () -> insertAssociation(productId, categoryId)
        );
    }

    @Test
    void rejectsAssociationWithUnknownCategory() {
        assertThrows(
                DataIntegrityViolationException.class,
                () -> insertAssociation(productId, UUID.randomUUID())
        );
    }

    @Test
    void rejectsAssociationWithUnknownProduct() {
        assertThrows(
                DataIntegrityViolationException.class,
                () -> insertAssociation(UUID.randomUUID(), categoryId)
        );
    }

    // Insère directement une traduction pour tester les règles PostgreSQL.
    private void insertTranslation(
            UUID translatedProductId,
            UUID languageId,
            String name
    ) {
        jdbcTemplate.update(
                """
                INSERT INTO product_translations (product_id, language_id, name)
                VALUES (?, ?, ?)
                """,
                translatedProductId,
                languageId,
                name
        );
    }

    // Insère directement une association pour tester ses clés.
    private void insertAssociation(
            UUID associatedProductId,
            UUID associatedCategoryId
    ) {
        jdbcTemplate.update(
                """
                INSERT INTO product_categories (product_id, category_id)
                VALUES (?, ?)
                """,
                associatedProductId,
                associatedCategoryId
        );
    }
}