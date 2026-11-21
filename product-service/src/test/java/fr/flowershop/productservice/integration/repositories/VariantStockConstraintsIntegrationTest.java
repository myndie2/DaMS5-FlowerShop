package fr.flowershop.productservice.integration.repositories;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.support.PostgresTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
@Transactional
@Tag("integration")
class VariantStockConstraintsIntegrationTest extends PostgresTestSupport {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private UUID variantId;

    @BeforeEach
    void setUp() {
        UUID vatId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO vats (vat_id, label, rate, country) VALUES (?, 'TVA 20%', 20.00, 'FR')",
                vatId
        );

        UUID productId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO products (product_id, vat_id, active) VALUES (?, ?, true)",
                productId,
                vatId
        );

        variantId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO variants (variant_id, product_id, sku) VALUES (?, ?, ?)",
                variantId,
                productId,
                "STOCK-" + variantId.toString().substring(0, 8).toUpperCase()
        );
    }

    @Test
    void insertsValidStock() {
        jdbcTemplate.update(
                "INSERT INTO variant_stocks (variant_id, quantity) VALUES (?, 12)",
                variantId
        );

        Integer quantity = jdbcTemplate.queryForObject(
                "SELECT quantity FROM variant_stocks WHERE variant_id = ?",
                Integer.class,
                variantId
        );

        assertEquals(12, quantity);
    }

    @Test
    void acceptsZeroQuantity() {
        jdbcTemplate.update(
                "INSERT INTO variant_stocks (variant_id, quantity) VALUES (?, 0)",
                variantId
        );

        Integer quantity = jdbcTemplate.queryForObject(
                "SELECT quantity FROM variant_stocks WHERE variant_id = ?",
                Integer.class,
                variantId
        );

        assertEquals(0, quantity);
    }

    @Test
    void rejectsNegativeQuantity() {
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "INSERT INTO variant_stocks (variant_id, quantity) VALUES (?, -1)",
                variantId
        ));
    }

    @Test
    void rejectsUnknownVariant() {
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "INSERT INTO variant_stocks (variant_id, quantity) VALUES (?, 5)",
                UUID.randomUUID()
        ));
    }

    @Test
    void rejectsSecondStockForSameVariant() {
        jdbcTemplate.update(
                "INSERT INTO variant_stocks (variant_id, quantity) VALUES (?, 5)",
                variantId
        );

        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "INSERT INTO variant_stocks (variant_id, quantity) VALUES (?, 8)",
                variantId
        ));
    }

    @Test
    void appliesUpdatedAtAndVersionDefaults() {
        jdbcTemplate.update(
                "INSERT INTO variant_stocks (variant_id, quantity) VALUES (?, 5)",
                variantId
        );

        Boolean hasUpdatedAt = jdbcTemplate.queryForObject(
                "SELECT updated_at IS NOT NULL FROM variant_stocks WHERE variant_id = ?",
                Boolean.class,
                variantId
        );
        Long version = jdbcTemplate.queryForObject(
                "SELECT version FROM variant_stocks WHERE variant_id = ?",
                Long.class,
                variantId
        );

        assertEquals(Boolean.TRUE, hasUpdatedAt);
        assertEquals(0L, version);
    }

    @Test
    void rejectsNegativeVersion() {
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "INSERT INTO variant_stocks (variant_id, quantity, version) VALUES (?, 5, -1)",
                variantId
        ));
    }

    @Test
    void retainsStockWhenVariantIsLogicallyDeleted() {
        jdbcTemplate.update(
                "INSERT INTO variant_stocks (variant_id, quantity) VALUES (?, 5)",
                variantId
        );

        jdbcTemplate.update(
                """
                UPDATE variants
                SET active = false, deleted_at = CURRENT_TIMESTAMP
                WHERE variant_id = ?
                """,
                variantId
        );

        Integer quantity = jdbcTemplate.queryForObject(
                "SELECT quantity FROM variant_stocks WHERE variant_id = ?",
                Integer.class,
                variantId
        );

        assertEquals(5, quantity);
    }
}
