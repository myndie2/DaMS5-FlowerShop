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
class VariantConstraintsIntegrationTest extends PostgresTestSupport {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private UUID vatId;
    private UUID productId;
    private UUID attributeId;

    @BeforeEach
    void setUp() {
        vatId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO vats (vat_id, label, rate, country) VALUES (?, 'TVA 20%', 20.00, 'FR')",
                vatId
        );

        productId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO products (product_id, vat_id, active) VALUES (?, ?, true)",
                productId,
                vatId
        );

        attributeId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO attributes (attribute_id, code, active) VALUES (?, 'COLOR', true)",
                attributeId
        );
    }

    @Test
    void createsActiveVariantByDefault() {
        UUID variantId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO variants (variant_id, product_id, sku) VALUES (?, ?, 'ROSE-001')",
                variantId,
                productId
        );

        Boolean active = jdbcTemplate.queryForObject(
                "SELECT active FROM variants WHERE variant_id = ?",
                Boolean.class,
                variantId
        );

        assertEquals(Boolean.TRUE, active);
    }

    @Test
    void rejectsVariantWithUnknownProduct() {
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "INSERT INTO variants (variant_id, product_id, sku) VALUES (?, ?, 'ROSE-001')",
                UUID.randomUUID(),
                UUID.randomUUID()
        ));
    }

    @Test
    void rejectsDuplicateSku() {
        jdbcTemplate.update(
                "INSERT INTO variants (variant_id, product_id, sku) VALUES (?, ?, 'UNIQUE-SKU-1')",
                UUID.randomUUID(),
                productId
        );

        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "INSERT INTO variants (variant_id, product_id, sku) VALUES (?, ?, 'UNIQUE-SKU-1')",
                UUID.randomUUID(),
                productId
        ));
    }

    @Test
    void rejectsInvalidSkuFormat() {
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "INSERT INTO variants (variant_id, product_id, sku) VALUES (?, ?, 'invalid lowercase')",
                UUID.randomUUID(),
                productId
        ));
    }

    @Test
    void rejectsDeletedVariantThatRemainsActive() {
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "INSERT INTO variants (variant_id, product_id, sku, active, deleted_at) VALUES (?, ?, 'SKU-DEL', true, NOW())",
                UUID.randomUUID(),
                productId
        ));
    }

    @Test
    void acceptsDeletedVariantWhenInactive() {
        UUID variantId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO variants (variant_id, product_id, sku, active, deleted_at) VALUES (?, ?, 'SKU-DEL', false, NOW())",
                variantId,
                productId
        );

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM variants WHERE variant_id = ?",
                Integer.class,
                variantId
        );

        assertEquals(1, count);
    }

    @Test
    void acceptsVariantAttributeAssociation() {
        UUID variantId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO variants (variant_id, product_id, sku) VALUES (?, ?, 'ROSE-RED')",
                variantId,
                productId
        );

        jdbcTemplate.update(
                "INSERT INTO variant_attributes (variant_id, attribute_id, value) VALUES (?, ?, 'Rouge')",
                variantId,
                attributeId
        );

        String value = jdbcTemplate.queryForObject(
                "SELECT value FROM variant_attributes WHERE variant_id = ? AND attribute_id = ?",
                String.class,
                variantId,
                attributeId
        );

        assertEquals("Rouge", value);
    }

    @Test
    void rejectsDuplicateAttributeOnSameVariant() {
        UUID variantId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO variants (variant_id, product_id, sku) VALUES (?, ?, 'ROSE-MULTI')",
                variantId,
                productId
        );

        jdbcTemplate.update(
                "INSERT INTO variant_attributes (variant_id, attribute_id, value) VALUES (?, ?, 'Rouge')",
                variantId,
                attributeId
        );

        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "INSERT INTO variant_attributes (variant_id, attribute_id, value) VALUES (?, ?, 'Bleu')",
                variantId,
                attributeId
        ));
    }

    @Test
    void rejectsVariantAttributeWithUnknownVariant() {
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "INSERT INTO variant_attributes (variant_id, attribute_id, value) VALUES (?, ?, 'Rouge')",
                UUID.randomUUID(),
                attributeId
        ));
    }

    @Test
    void rejectsVariantAttributeWithUnknownAttribute() {
        UUID variantId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO variants (variant_id, product_id, sku) VALUES (?, ?, 'ROSE-UNKNOWN-ATTR')",
                variantId,
                productId
        );

        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "INSERT INTO variant_attributes (variant_id, attribute_id, value) VALUES (?, ?, 'Rouge')",
                variantId,
                UUID.randomUUID()
        ));
    }

    @Test
    void rejectsBlankValueInVariantAttribute() {
        UUID variantId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO variants (variant_id, product_id, sku) VALUES (?, ?, 'ROSE-BLANK-VAL')",
                variantId,
                productId
        );

        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "INSERT INTO variant_attributes (variant_id, attribute_id, value) VALUES (?, ?, '   ')",
                variantId,
                attributeId
        ));
    }
}
