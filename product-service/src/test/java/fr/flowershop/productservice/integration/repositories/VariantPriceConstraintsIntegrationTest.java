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

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
@Transactional
@Tag("integration")
class VariantPriceConstraintsIntegrationTest extends PostgresTestSupport {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private UUID vatId;
    private UUID productId;
    private UUID variantId;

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
        variantId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO variants (variant_id, product_id, sku) VALUES (?, ?, 'PRICE-SQL')",
                variantId,
                productId
        );
    }

    @Test
    void acceptsValidPriceAndDefaultsVersion() {
        insertPrice(variantId, new BigDecimal("12.34"));

        assertEquals(new BigDecimal("12.34"), jdbcTemplate.queryForObject(
                "SELECT amount_ht FROM variant_prices WHERE variant_id = ?",
                BigDecimal.class,
                variantId
        ));
        assertEquals(0L, jdbcTemplate.queryForObject(
                "SELECT version FROM variant_prices WHERE variant_id = ?",
                Long.class,
                variantId
        ));
    }

    @Test
    void acceptsZeroPrice() {
        insertPrice(variantId, BigDecimal.ZERO);

        assertEquals(new BigDecimal("0.00"), jdbcTemplate.queryForObject(
                "SELECT amount_ht FROM variant_prices WHERE variant_id = ?",
                BigDecimal.class,
                variantId
        ));
    }

    @Test
    void rejectsNegativePrice() {
        assertThrows(DataIntegrityViolationException.class,
                () -> insertPrice(variantId, new BigDecimal("-0.01")));
    }

    @Test
    void rejectsUnknownVariant() {
        assertThrows(DataIntegrityViolationException.class,
                () -> insertPrice(UUID.randomUUID(), new BigDecimal("12.34")));
    }

    @Test
    void rejectsSecondPriceForSameVariant() {
        insertPrice(variantId, new BigDecimal("12.34"));

        assertThrows(DataIntegrityViolationException.class,
                () -> insertPrice(variantId, new BigDecimal("13.34")));
    }

    @Test
    void storesNumericWithTwoDecimalPlaces() {
        insertPrice(variantId, new BigDecimal("12.3"));

        assertEquals(new BigDecimal("12.30"), jdbcTemplate.queryForObject(
                "SELECT amount_ht FROM variant_prices WHERE variant_id = ?",
                BigDecimal.class,
                variantId
        ));
    }

    @Test
    void rejectsMissingUpdateTimestamp() {
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "INSERT INTO variant_prices (variant_id, amount_ht) VALUES (?, ?)",
                variantId,
                new BigDecimal("12.34")
        ));
    }

    private void insertPrice(UUID id, BigDecimal amountHt) {
        jdbcTemplate.update(
                "INSERT INTO variant_prices (variant_id, amount_ht, updated_at) VALUES (?, ?, CURRENT_TIMESTAMP)",
                id,
                amountHt
        );
    }
}
