package fr.flowershop.productservice.integration.services;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.services.VariantStockService;
import fr.flowershop.productservice.exceptions.InvalidStockQuantityException;
import fr.flowershop.productservice.exceptions.ProductNotFoundException;
import fr.flowershop.productservice.exceptions.VariantNotFoundException;
import fr.flowershop.productservice.exceptions.VariantStockAlreadyInitializedException;
import fr.flowershop.productservice.exceptions.VariantStockConflictException;
import fr.flowershop.productservice.exceptions.VariantStockNotInitializedException;
import fr.flowershop.productservice.models.Product;
import fr.flowershop.productservice.models.Variant;
import fr.flowershop.productservice.models.VariantStock;
import fr.flowershop.productservice.repositories.ProductRepository;
import fr.flowershop.productservice.repositories.VariantRepository;
import fr.flowershop.productservice.repositories.VariantStockRepository;
import fr.flowershop.productservice.services.VariantStockService.VariantStockResult;
import fr.flowershop.productservice.services.VariantStockService.VariantStockState;
import fr.flowershop.productservice.support.PostgresTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.test.context.support.WithMockUser;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@Transactional
@WithMockUser(roles = "ADMIN")
@Tag("integration")
class VariantStockServiceIntegrationTest extends PostgresTestSupport {

    @Autowired
    private VariantStockService variantStockService;

    @Autowired
    private VariantStockRepository variantStockRepository;

    @Autowired
    private VariantRepository variantRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private UUID productId;
    private UUID variantId;

    @BeforeEach
    void setUp() {
        UUID vatId = UUID.randomUUID();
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

        variantId = createVariant("STOCK-BASE", true);
    }

    @Test
    void initializesPositiveQuantity() {
        VariantStockResult result = variantStockService.initialize(variantId, 12);
        VariantStock stock = result.stock();

        assertEquals(variantId, stock.getVariantId());
        assertEquals(12, stock.getQuantity());
        assertNotNull(stock.getUpdatedAt());
        assertEquals(0L, stock.getVersion());
        assertTrue(result.available());
        assertTrue(variantStockRepository.existsByVariantId(variantId));
    }

    @Test
    void initializesZeroQuantity() {
        VariantStockResult result = variantStockService.initialize(variantId, 0);

        assertEquals(0, result.stock().getQuantity());
        assertFalse(result.available());
    }

    @Test
    void rejectsNegativeQuantity() {
        assertThrows(
                InvalidStockQuantityException.class,
                () -> variantStockService.initialize(variantId, -1)
        );
    }

    @Test
    void rejectsSecondInitialization() {
        variantStockService.initialize(variantId, 4);

        assertThrows(
                VariantStockAlreadyInitializedException.class,
                () -> variantStockService.initialize(variantId, 8)
        );
    }

    @Test
    void rejectsUnknownVariant() {
        assertThrows(
                VariantNotFoundException.class,
                () -> variantStockService.initialize(UUID.randomUUID(), 4)
        );
    }

    @Test
    void rejectsDeletedVariant() {
        softDeleteVariant(variantId);

        assertThrows(
                VariantNotFoundException.class,
                () -> variantStockService.initialize(variantId, 4)
        );
    }

    @Test
    void rejectsDeletedParentProduct() {
        softDeleteProduct();

        assertThrows(
                ProductNotFoundException.class,
                () -> variantStockService.initialize(variantId, 4)
        );
    }

    @Test
    void initializesInactiveVariant() {
        Variant variant = variantRepository.findById(variantId).orElseThrow();
        variant.setActive(false);
        variantRepository.flush();

        VariantStockResult result = variantStockService.initialize(variantId, 6);

        assertEquals(6, result.stock().getQuantity());
        assertFalse(result.available());
    }

    @Test
    void findsInitializedStock() {
        VariantStock initialized = variantStockService.initialize(variantId, 9).stock();

        VariantStock found = variantStockService.findByVariantId(variantId);

        assertEquals(initialized.getVariantId(), found.getVariantId());
        assertEquals(9, found.getQuantity());
    }

    @Test
    void distinguishesUninitializedStockFromZeroQuantity() {
        UUID uninitializedVariantId = createVariant("STOCK-NONE", true);
        variantStockService.initialize(variantId, 0);

        assertEquals(0, variantStockService.findByVariantId(variantId).getQuantity());
        assertThrows(
                VariantStockNotInitializedException.class,
                () -> variantStockService.findByVariantId(uninitializedVariantId)
        );
    }

    @Test
    void doesNotExposeStockOfDeletedVariant() {
        variantStockService.initialize(variantId, 5);
        softDeleteVariant(variantId);

        assertThrows(
                VariantNotFoundException.class,
                () -> variantStockService.findByVariantId(variantId)
        );
    }

    @Test
    void replacesQuantity() {
        VariantStock stock = variantStockService.initialize(variantId, 5).stock();

        VariantStock updated = variantStockService.update(
                variantId,
                14,
                stock.getVersion()
        ).stock();

        assertEquals(14, updated.getQuantity());
    }

    @Test
    void incrementsVersionAfterUpdate() {
        VariantStock stock = variantStockService.initialize(variantId, 5).stock();

        VariantStock updated = variantStockService.update(
                variantId,
                7,
                stock.getVersion()
        ).stock();

        assertEquals(1L, updated.getVersion());
    }

    @Test
    void updatesTimestampAfterEffectiveModification() {
        VariantStock stock = variantStockService.initialize(variantId, 5).stock();
        Instant oldUpdatedAt = Instant.parse("2000-01-01T00:00:00Z");
        stock.setUpdatedAt(oldUpdatedAt);
        variantStockRepository.flush();

        VariantStock updated = variantStockService.update(
                variantId,
                6,
                stock.getVersion()
        ).stock();

        assertTrue(updated.getUpdatedAt().isAfter(oldUpdatedAt));
    }

    @Test
    void keepsVersionAndTimestampWhenQuantityIsUnchanged() {
        VariantStock stock = variantStockService.initialize(variantId, 5).stock();
        Instant initialUpdatedAt = stock.getUpdatedAt();
        OffsetDateTime initialStoredUpdatedAt = jdbcTemplate.queryForObject(
                "SELECT updated_at FROM variant_stocks WHERE variant_id = ?",
                OffsetDateTime.class,
                variantId
        );

        VariantStock unchanged = variantStockService.update(
                variantId,
                stock.getQuantity(),
                stock.getVersion()
        ).stock();

        Long storedVersion = jdbcTemplate.queryForObject(
                "SELECT version FROM variant_stocks WHERE variant_id = ?",
                Long.class,
                variantId
        );
        OffsetDateTime storedUpdatedAt = jdbcTemplate.queryForObject(
                "SELECT updated_at FROM variant_stocks WHERE variant_id = ?",
                OffsetDateTime.class,
                variantId
        );

        assertEquals(0L, unchanged.getVersion());
        assertEquals(initialUpdatedAt, unchanged.getUpdatedAt());
        assertEquals(0L, storedVersion);
        assertEquals(initialStoredUpdatedAt, storedUpdatedAt);
    }

    @Test
    void rejectsStaleExpectedVersion() {
        VariantStock stock = variantStockService.initialize(variantId, 5).stock();
        VariantStock updated = variantStockService.update(variantId, 8, stock.getVersion()).stock();

        assertEquals(8, updated.getQuantity());
        assertEquals(1L, updated.getVersion());
        assertThrows(
                VariantStockConflictException.class,
                () -> variantStockService.update(variantId, 11, 0L)
        );
    }

    @Test
    void rejectsUpdateOfUninitializedStock() {
        assertThrows(
                VariantStockNotInitializedException.class,
                () -> variantStockService.update(variantId, 3, 0L)
        );
    }

    @Test
    void rejectsUpdateAfterVariantDeletion() {
        VariantStock stock = variantStockService.initialize(variantId, 5).stock();
        softDeleteVariant(variantId);

        assertThrows(
                VariantNotFoundException.class,
                () -> variantStockService.update(variantId, 3, stock.getVersion())
        );
    }

    @Test
    void listsAllProductVariantsIncludingUninitializedStocks() {
        UUID zeroStockVariantId = createVariant("STOCK-ZERO", true);
        UUID uninitializedVariantId = createVariant("STOCK-NONE-LIST", true);
        variantStockService.initialize(variantId, 5);
        variantStockService.initialize(zeroStockVariantId, 0);

        List<VariantStockState> states = variantStockService.findAllByProductId(productId);

        assertEquals(3, states.size());
        assertEquals(5, stateFor(states, variantId).stock().orElseThrow().getQuantity());
        assertTrue(stateFor(states, variantId).available());
        assertEquals(0, stateFor(states, zeroStockVariantId).stock().orElseThrow().getQuantity());
        assertFalse(stateFor(states, zeroStockVariantId).available());
        assertTrue(stateFor(states, uninitializedVariantId).stock().isEmpty());
        assertFalse(stateFor(states, uninitializedVariantId).available());
    }

    @Test
    void calculatesCommercialAvailabilityFromAllRequiredStates() {
        UUID zeroStockVariantId = createVariant("AVAIL-ZERO", true);
        UUID uninitializedVariantId = createVariant("AVAIL-NONE", true);
        UUID inactiveVariantId = createVariant("AVAIL-INACTIVE", false);
        variantStockService.initialize(variantId, 5);
        variantStockService.initialize(zeroStockVariantId, 0);
        variantStockService.initialize(inactiveVariantId, 5);

        assertTrue(variantStockService.isCommerciallyAvailable(variantId));
        assertFalse(variantStockService.isCommerciallyAvailable(zeroStockVariantId));
        assertFalse(variantStockService.isCommerciallyAvailable(uninitializedVariantId));
        assertFalse(variantStockService.isCommerciallyAvailable(inactiveVariantId));

        Product product = productRepository.findById(productId).orElseThrow();
        product.setActive(false);
        productRepository.flush();

        assertFalse(variantStockService.isCommerciallyAvailable(variantId));
    }

    @Test
    void rejectsListingForUnknownProduct() {
        assertThrows(
                ProductNotFoundException.class,
                () -> variantStockService.findAllByProductId(UUID.randomUUID())
        );
    }

    private UUID createVariant(String sku, boolean active) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO variants (variant_id, product_id, sku, active) VALUES (?, ?, ?, ?)",
                id,
                productId,
                sku,
                active
        );
        return id;
    }

    private void softDeleteVariant(UUID id) {
        Variant variant = variantRepository.findById(id).orElseThrow();
        variant.setActive(false);
        variant.setDeletedAt(Instant.now());
        variantRepository.flush();
    }

    private void softDeleteProduct() {
        Product product = productRepository.findById(productId).orElseThrow();
        product.setActive(false);
        product.setDeletedAt(Instant.now());
        productRepository.flush();
    }

    private VariantStockState stateFor(List<VariantStockState> states, UUID id) {
        return states.stream()
                .filter(state -> state.variantId().equals(id))
                .findFirst()
                .orElseThrow();
    }
}
