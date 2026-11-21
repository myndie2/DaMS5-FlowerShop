package fr.flowershop.productservice.integration.services;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.services.StockReservationService;
import fr.flowershop.productservice.services.StockReservationResult;
import fr.flowershop.productservice.services.StockReservationLine;
import fr.flowershop.productservice.services.StockReservationCommand;
import fr.flowershop.productservice.exceptions.InsufficientStockException;
import fr.flowershop.productservice.exceptions.ProductNotFoundException;
import fr.flowershop.productservice.exceptions.VariantNotFoundException;
import fr.flowershop.productservice.exceptions.VariantStockNotInitializedException;
import fr.flowershop.productservice.exceptions.VariantUnavailableForReservationException;
import fr.flowershop.productservice.repositories.StockReservationItemRepository;
import fr.flowershop.productservice.support.PostgresTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

@SpringBootTest(properties = "flowershop.stock-reservations.duration=PT15M")
@Import(StockReservationStockIntegrationTest.FixedClockConfiguration.class)
@Tag("integration")
class StockReservationStockIntegrationTest extends PostgresTestSupport {

    private static final Instant REFERENCE_TIME =
            Instant.parse("2026-11-18T12:00:00Z");
    private static final long TIMEOUT_SECONDS = 10;
    private static final int FIRST_INITIAL_QUANTITY = 10;
    private static final int SECOND_INITIAL_QUANTITY = 8;

    @Autowired
    private StockReservationService reservationService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoSpyBean
    private StockReservationItemRepository reservationItemRepository;

    private final List<UUID> orderIds = new ArrayList<>();
    private UUID vatId;
    private UUID productId;
    private UUID firstVariantId;
    private UUID secondVariantId;

    @BeforeEach
    void setUp() {
        vatId = UUID.randomUUID();
        productId = UUID.randomUUID();
        firstVariantId = UUID.randomUUID();
        secondVariantId = UUID.randomUUID();

        jdbcTemplate.update(
                "INSERT INTO vats (vat_id, label, rate, country) VALUES (?, 'TVA 20%', 20.00, 'FR')",
                vatId
        );
        jdbcTemplate.update(
                "INSERT INTO products (product_id, vat_id, active) VALUES (?, ?, true)",
                productId,
                vatId
        );
        insertVariant(firstVariantId, "RESERVE-FIRST");
        insertVariant(secondVariantId, "RESERVE-SECOND");
        jdbcTemplate.update(
                "INSERT INTO variant_stocks (variant_id, quantity) VALUES (?, ?), (?, ?)",
                firstVariantId,
                FIRST_INITIAL_QUANTITY,
                secondVariantId,
                SECOND_INITIAL_QUANTITY
        );
    }

    @AfterEach
    void cleanUp() {
        for (UUID orderId : orderIds) {
            jdbcTemplate.update(
                    "DELETE FROM stock_reservation_items WHERE order_id = ?",
                    orderId
            );
            jdbcTemplate.update(
                    "DELETE FROM stock_reservations WHERE order_id = ?",
                    orderId
            );
        }
        jdbcTemplate.update(
                "DELETE FROM variant_stocks WHERE variant_id IN (?, ?)",
                firstVariantId,
                secondVariantId
        );
        jdbcTemplate.update(
                "DELETE FROM variants WHERE variant_id IN (?, ?)",
                firstVariantId,
                secondVariantId
        );
        jdbcTemplate.update("DELETE FROM products WHERE product_id = ?", productId);
        jdbcTemplate.update("DELETE FROM vats WHERE vat_id = ?", vatId);
    }

    @Test
    void reservesSingleVariantAndPersistsItem() {
        StockReservationCommand command = command(
                new StockReservationLine(firstVariantId, 4)
        );

        StockReservationResult result = reservationService.create(command);

        assertTrue(result.newlyCreated());
        assertEquals(6, stockQuantity(firstVariantId));
        assertEquals(1L, stockVersion(firstVariantId));
        assertEquals(REFERENCE_TIME, stockUpdatedAt(firstVariantId));
        assertEquals(4, itemQuantity(command.orderId(), firstVariantId));
        assertEquals(1L, reservationCount(command.orderId()));
    }

    @Test
    void reservesMultipleVariantsAtomically() {
        StockReservationCommand command = command(
                new StockReservationLine(secondVariantId, 5),
                new StockReservationLine(firstVariantId, 3)
        );

        StockReservationResult result = reservationService.create(command);

        assertEquals(2, result.lines().size());
        assertEquals(7, stockQuantity(firstVariantId));
        assertEquals(3, stockQuantity(secondVariantId));
        assertEquals(3, itemQuantity(command.orderId(), firstVariantId));
        assertEquals(5, itemQuantity(command.orderId(), secondVariantId));
    }

    @Test
    void rollsBackEntireReservationWhenOneStockIsInsufficient() {
        StockReservationCommand command = command(
                new StockReservationLine(firstVariantId, 3),
                new StockReservationLine(secondVariantId, 9)
        );

        assertThrows(InsufficientStockException.class, () ->
                reservationService.create(command)
        );

        assertUnchangedStocks();
        assertEquals(0L, reservationCount(command.orderId()));
        assertEquals(0L, itemCount(command.orderId()));
    }

    @Test
    void rejectsUnknownVariantWithoutMovingStock() {
        StockReservationCommand command = command(
                new StockReservationLine(UUID.randomUUID(), 1)
        );

        assertThrows(VariantNotFoundException.class, () ->
                reservationService.create(command)
        );

        assertUnchangedStocks();
        assertEquals(0L, reservationCount(command.orderId()));
    }

    @Test
    void rejectsUninitializedStockWithoutMovingOtherStocks() {
        jdbcTemplate.update(
                "DELETE FROM variant_stocks WHERE variant_id = ?",
                secondVariantId
        );
        StockReservationCommand command = command(
                new StockReservationLine(firstVariantId, 2),
                new StockReservationLine(secondVariantId, 1)
        );

        assertThrows(VariantStockNotInitializedException.class, () ->
                reservationService.create(command)
        );

        assertEquals(FIRST_INITIAL_QUANTITY, stockQuantity(firstVariantId));
        assertEquals(0L, reservationCount(command.orderId()));
    }

    @ParameterizedTest
    @EnumSource(InvalidCatalogState.class)
    void rejectsInactiveOrDeletedCatalog(InvalidCatalogState state) {
        applyCatalogState(state);
        StockReservationCommand command = command(
                new StockReservationLine(firstVariantId, 1)
        );

        RuntimeException failure = assertThrows(RuntimeException.class, () ->
                reservationService.create(command)
        );

        if (state == InvalidCatalogState.DELETED_VARIANT) {
            assertInstanceOf(VariantNotFoundException.class, failure);
        } else if (state == InvalidCatalogState.DELETED_PRODUCT) {
            assertInstanceOf(ProductNotFoundException.class, failure);
        } else {
            assertInstanceOf(VariantUnavailableForReservationException.class, failure);
        }
        assertUnchangedStocks();
        assertEquals(0L, reservationCount(command.orderId()));
    }

    @Test
    void allowsOnlyOneConcurrentReservationOnSameStock() throws Exception {
        StockReservationCommand first = command(
                new StockReservationLine(firstVariantId, 7)
        );
        StockReservationCommand second = command(
                new StockReservationLine(firstVariantId, 6)
        );

        List<CreationOutcome> outcomes = runConcurrently(first, second);
        CreationOutcome success = singleSuccess(outcomes);
        Throwable failure = singleFailure(outcomes);
        int reservedQuantity = success.command().lines().getFirst().quantity();

        assertInstanceOf(InsufficientStockException.class, failure);
        assertEquals(FIRST_INITIAL_QUANTITY - reservedQuantity, stockQuantity(firstVariantId));
        assertEquals(1L, totalReservationCount(first.orderId(), second.orderId()));
        assertEquals(1L, totalItemCount(first.orderId(), second.orderId()));
    }

    @Test
    void allowsOnlyOneConcurrentMultiVariantReservation() throws Exception {
        StockReservationCommand first = command(
                new StockReservationLine(firstVariantId, 7),
                new StockReservationLine(secondVariantId, 6)
        );
        StockReservationCommand second = command(
                new StockReservationLine(secondVariantId, 3),
                new StockReservationLine(firstVariantId, 4)
        );

        List<CreationOutcome> outcomes = runConcurrently(first, second);
        CreationOutcome success = singleSuccess(outcomes);
        Throwable failure = singleFailure(outcomes);
        StockReservationLine firstLine = lineFor(success.command(), firstVariantId);
        StockReservationLine secondLine = lineFor(success.command(), secondVariantId);

        assertInstanceOf(InsufficientStockException.class, failure);
        assertEquals(FIRST_INITIAL_QUANTITY - firstLine.quantity(), stockQuantity(firstVariantId));
        assertEquals(SECOND_INITIAL_QUANTITY - secondLine.quantity(), stockQuantity(secondVariantId));
        assertEquals(1L, totalReservationCount(first.orderId(), second.orderId()));
        assertEquals(2L, totalItemCount(first.orderId(), second.orderId()));
    }

    @Test
    void rollsBackStocksAndHeaderWhenItemPersistenceFails() {
        doThrow(new DataIntegrityViolationException("Simulated item persistence failure"))
                .when(reservationItemRepository)
                .saveAllAndFlush(any());
        StockReservationCommand command = command(
                new StockReservationLine(firstVariantId, 4)
        );

        assertThrows(DataIntegrityViolationException.class, () ->
                reservationService.create(command)
        );

        assertUnchangedStocks();
        assertEquals(0L, reservationCount(command.orderId()));
        assertEquals(0L, itemCount(command.orderId()));
    }

    private StockReservationCommand command(StockReservationLine... lines) {
        UUID orderId = UUID.randomUUID();
        orderIds.add(orderId);
        return new StockReservationCommand(orderId, List.of(lines));
    }

    private void insertVariant(UUID variantId, String sku) {
        jdbcTemplate.update(
                "INSERT INTO variants (variant_id, product_id, sku) VALUES (?, ?, ?)",
                variantId,
                productId,
                sku
        );
    }

    private void applyCatalogState(InvalidCatalogState state) {
        switch (state) {
            case INACTIVE_VARIANT -> jdbcTemplate.update(
                    "UPDATE variants SET active = false WHERE variant_id = ?",
                    firstVariantId
            );
            case DELETED_VARIANT -> jdbcTemplate.update(
                    "UPDATE variants SET active = false, deleted_at = ? WHERE variant_id = ?",
                    Timestamp.from(REFERENCE_TIME),
                    firstVariantId
            );
            case INACTIVE_PRODUCT -> jdbcTemplate.update(
                    "UPDATE products SET active = false WHERE product_id = ?",
                    productId
            );
            case DELETED_PRODUCT -> jdbcTemplate.update(
                    "UPDATE products SET active = false, deleted_at = ? WHERE product_id = ?",
                    Timestamp.from(REFERENCE_TIME),
                    productId
            );
        }
    }

    private List<CreationOutcome> runConcurrently(
            StockReservationCommand first,
            StockReservationCommand second
    ) throws Exception {
        CyclicBarrier start = new CyclicBarrier(2);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            Future<CreationOutcome> firstFuture = executor.submit(
                    concurrentCreation(start, first)
            );
            Future<CreationOutcome> secondFuture = executor.submit(
                    concurrentCreation(start, second)
            );

            return List.of(
                    firstFuture.get(TIMEOUT_SECONDS, TimeUnit.SECONDS),
                    secondFuture.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            );
        } finally {
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(TIMEOUT_SECONDS, TimeUnit.SECONDS));
        }
    }

    private Callable<CreationOutcome> concurrentCreation(
            CyclicBarrier start,
            StockReservationCommand command
    ) {
        return () -> {
            start.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);

            try {
                return CreationOutcome.success(command, reservationService.create(command));
            } catch (RuntimeException exception) {
                return CreationOutcome.failure(command, exception);
            }
        };
    }

    private CreationOutcome singleSuccess(List<CreationOutcome> outcomes) {
        List<CreationOutcome> successes = outcomes.stream()
                .filter(outcome -> outcome.failure() == null)
                .toList();

        assertEquals(1, successes.size(), outcomes::toString);
        return successes.getFirst();
    }

    private Throwable singleFailure(List<CreationOutcome> outcomes) {
        List<Throwable> failures = outcomes.stream()
                .map(CreationOutcome::failure)
                .filter(failure -> failure != null)
                .toList();

        assertEquals(1, failures.size(), outcomes::toString);
        return failures.getFirst();
    }

    private StockReservationLine lineFor(
            StockReservationCommand command,
            UUID variantId
    ) {
        return command.lines().stream()
                .filter(line -> line.variantId().equals(variantId))
                .findFirst()
                .orElseThrow();
    }

    private void assertUnchangedStocks() {
        assertEquals(FIRST_INITIAL_QUANTITY, stockQuantity(firstVariantId));
        assertEquals(SECOND_INITIAL_QUANTITY, stockQuantity(secondVariantId));
    }

    private int stockQuantity(UUID variantId) {
        return jdbcTemplate.queryForObject(
                "SELECT quantity FROM variant_stocks WHERE variant_id = ?",
                Integer.class,
                variantId
        );
    }

    private long stockVersion(UUID variantId) {
        Long version = jdbcTemplate.queryForObject(
                "SELECT version FROM variant_stocks WHERE variant_id = ?",
                Long.class,
                variantId
        );
        return version.longValue();
    }

    private Instant stockUpdatedAt(UUID variantId) {
        return jdbcTemplate.queryForObject(
                "SELECT updated_at FROM variant_stocks WHERE variant_id = ?",
                Instant.class,
                variantId
        );
    }

    private int itemQuantity(UUID orderId, UUID variantId) {
        return jdbcTemplate.queryForObject(
                """
                SELECT quantity FROM stock_reservation_items
                WHERE order_id = ? AND variant_id = ?
                """,
                Integer.class,
                orderId,
                variantId
        );
    }

    private long reservationCount(UUID orderId) {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM stock_reservations WHERE order_id = ?",
                Long.class,
                orderId
        );
        return count.longValue();
    }

    private long itemCount(UUID orderId) {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM stock_reservation_items WHERE order_id = ?",
                Long.class,
                orderId
        );
        return count.longValue();
    }

    private long totalReservationCount(UUID firstOrderId, UUID secondOrderId) {
        return reservationCount(firstOrderId) + reservationCount(secondOrderId);
    }

    private long totalItemCount(UUID firstOrderId, UUID secondOrderId) {
        return itemCount(firstOrderId) + itemCount(secondOrderId);
    }

    private enum InvalidCatalogState {
        INACTIVE_VARIANT,
        DELETED_VARIANT,
        INACTIVE_PRODUCT,
        DELETED_PRODUCT
    }

    private record CreationOutcome(
            StockReservationCommand command,
            StockReservationResult result,
            Throwable failure
    ) {

        private static CreationOutcome success(
                StockReservationCommand command,
                StockReservationResult result
        ) {
            return new CreationOutcome(command, result, null);
        }

        private static CreationOutcome failure(
                StockReservationCommand command,
                Throwable failure
        ) {
            return new CreationOutcome(command, null, failure);
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedClockConfiguration {

        @Bean
        @Primary
        Clock fixedStockReservationClock() {
            return Clock.fixed(REFERENCE_TIME, ZoneOffset.UTC);
        }
    }
}
