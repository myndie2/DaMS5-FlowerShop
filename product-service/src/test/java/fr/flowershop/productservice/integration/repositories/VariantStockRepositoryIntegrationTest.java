package fr.flowershop.productservice.integration.repositories;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.repositories.VariantStockRepository;
import fr.flowershop.productservice.models.VariantStock;
import fr.flowershop.productservice.support.PostgresTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@Tag("integration")
class VariantStockRepositoryIntegrationTest extends PostgresTestSupport {

    @Autowired
    private VariantStockRepository variantStockRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private UUID vatId;
    private UUID productId;
    private UUID variantId;
    private TransactionTemplate transactionTemplate;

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
                "INSERT INTO variants (variant_id, product_id, sku) VALUES (?, ?, ?)",
                variantId,
                productId,
                "STOCK-" + variantId.toString().substring(0, 8).toUpperCase()
        );

        transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @AfterEach
    void cleanUp() {
        jdbcTemplate.update("DELETE FROM variant_stocks WHERE variant_id = ?", variantId);
        jdbcTemplate.update("DELETE FROM variants WHERE variant_id = ?", variantId);
        jdbcTemplate.update("DELETE FROM products WHERE product_id = ?", productId);
        jdbcTemplate.update("DELETE FROM vats WHERE vat_id = ?", vatId);
    }

    @Test
    void persistsVariantStock() {
        Instant updatedAt = Instant.parse("2026-11-09T10:15:30Z");

        VariantStock saved = variantStockRepository.saveAndFlush(
                new VariantStock(variantId, 12, updatedAt)
        );

        assertEquals(variantId, saved.getVariantId());
        assertEquals(12, saved.getQuantity());
        assertEquals(updatedAt, saved.getUpdatedAt());
        assertEquals(0L, saved.getVersion());
    }

    @Test
    void findsStockByVariantIdAndChecksItsExistence() {
        variantStockRepository.saveAndFlush(
                new VariantStock(variantId, 7, Instant.parse("2026-11-09T11:00:00Z"))
        );

        VariantStock found = variantStockRepository.findByVariantId(variantId).orElseThrow();

        assertEquals(variantId, found.getVariantId());
        assertEquals(7, found.getQuantity());
        assertTrue(variantStockRepository.existsByVariantId(variantId));
    }

    @Test
    void mapsFieldsToTheirSqlColumns() {
        Instant updatedAt = Instant.parse("2026-11-09T12:30:45Z");
        variantStockRepository.saveAndFlush(new VariantStock(variantId, 19, updatedAt));

        UUID storedVariantId = jdbcTemplate.queryForObject(
                "SELECT variant_id FROM variant_stocks WHERE variant_id = ?",
                UUID.class,
                variantId
        );
        Integer storedQuantity = jdbcTemplate.queryForObject(
                "SELECT quantity FROM variant_stocks WHERE variant_id = ?",
                Integer.class,
                variantId
        );
        OffsetDateTime storedUpdatedAt = jdbcTemplate.queryForObject(
                "SELECT updated_at FROM variant_stocks WHERE variant_id = ?",
                OffsetDateTime.class,
                variantId
        );
        Long storedVersion = jdbcTemplate.queryForObject(
                "SELECT version FROM variant_stocks WHERE variant_id = ?",
                Long.class,
                variantId
        );

        assertEquals(variantId, storedVariantId);
        assertEquals(19, storedQuantity);
        assertEquals(updatedAt, storedUpdatedAt.toInstant());
        assertEquals(0L, storedVersion);
    }

    @Test
    void readsPersistedUpdatedAt() {
        Instant updatedAt = Instant.parse("2026-11-09T14:20:00Z");
        variantStockRepository.saveAndFlush(new VariantStock(variantId, 3, updatedAt));

        VariantStock found = variantStockRepository.findById(variantId).orElseThrow();

        assertEquals(updatedAt, found.getUpdatedAt());
    }

    @Test
    void incrementsVersionAfterUpdate() {
        VariantStock stock = variantStockRepository.saveAndFlush(
                new VariantStock(variantId, 4, Instant.parse("2026-11-09T15:00:00Z"))
        );
        assertEquals(0L, stock.getVersion());

        stock.setQuantity(6);
        VariantStock updated = variantStockRepository.saveAndFlush(stock);

        assertEquals(1L, updated.getVersion());
        assertEquals(6, updated.getQuantity());
    }

    @Test
    void rejectsConcurrentWriteWithStaleVersion() {
        variantStockRepository.saveAndFlush(
                new VariantStock(variantId, 5, Instant.parse("2026-11-09T16:00:00Z"))
        );

        VariantStock firstWriter = transactionTemplate.execute(status ->
                variantStockRepository.findById(variantId).orElseThrow()
        );
        VariantStock secondWriter = transactionTemplate.execute(status ->
                variantStockRepository.findById(variantId).orElseThrow()
        );

        assertEquals(0L, firstWriter.getVersion());
        assertEquals(0L, secondWriter.getVersion());

        firstWriter.setQuantity(8);
        transactionTemplate.executeWithoutResult(status ->
                variantStockRepository.saveAndFlush(firstWriter)
        );

        secondWriter.setQuantity(11);
        assertThrows(ObjectOptimisticLockingFailureException.class, () ->
                transactionTemplate.executeWithoutResult(status ->
                        variantStockRepository.saveAndFlush(secondWriter)
                )
        );

        Integer finalQuantity = jdbcTemplate.queryForObject(
                "SELECT quantity FROM variant_stocks WHERE variant_id = ?",
                Integer.class,
                variantId
        );
        Long finalVersion = jdbcTemplate.queryForObject(
                "SELECT version FROM variant_stocks WHERE variant_id = ?",
                Long.class,
                variantId
        );

        assertEquals(8, finalQuantity);
        assertEquals(1L, finalVersion);
    }
}
