package fr.flowershop.productservice.integration.services;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.services.StockReservationService;
import fr.flowershop.productservice.services.StockReservationResult;
import fr.flowershop.productservice.services.StockReservationLine;
import fr.flowershop.productservice.services.StockReservationFingerprintCalculator;
import fr.flowershop.productservice.services.StockReservationCommand;
import fr.flowershop.productservice.exceptions.StockReservationRequestConflictException;
import fr.flowershop.productservice.models.StockReservationStatus;
import fr.flowershop.productservice.support.PostgresTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = "flowershop.stock-reservations.duration=PT15M")
@Import(StockReservationServiceIntegrationTest.FixedClockConfiguration.class)
@Tag("integration")
class StockReservationServiceIntegrationTest extends PostgresTestSupport {

    private static final Instant REFERENCE_TIME =
            Instant.parse("2026-11-18T12:00:00Z");
    private static final long TIMEOUT_SECONDS = 10;
    @Autowired
    private StockReservationService reservationService;

    @Autowired
    private StockReservationFingerprintCalculator fingerprintCalculator;

    @Autowired
    private JdbcTemplate jdbcTemplate;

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
        insertVariant(firstVariantId, "IDEMPOTENCE-FIRST");
        insertVariant(secondVariantId, "IDEMPOTENCE-SECOND");
        jdbcTemplate.update(
                "INSERT INTO variant_stocks (variant_id, quantity) VALUES (?, 20), (?, 20)",
                firstVariantId,
                secondVariantId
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
    void createsReservationOnFirstRequest() {
        StockReservationCommand command = command(
                new StockReservationLine(firstVariantId, 2)
        );

        StockReservationResult result = reservationService.create(command);

        assertTrue(result.newlyCreated());
        assertEquals(StockReservationStatus.RESERVED, result.status());
        assertEquals(REFERENCE_TIME, result.createdAt());
        assertEquals(REFERENCE_TIME.plusSeconds(900), result.expiresAt());
        assertEquals(1L, reservationCount(result.orderId()));
        assertEquals(1L, reservationItemCount(result.orderId()));
        assertEquals(18, stockQuantity(firstVariantId));
    }

    @Test
    void returnsExistingReservationForIdenticalRetry() {
        StockReservationCommand command = command(
                new StockReservationLine(firstVariantId, 2)
        );

        StockReservationResult created = reservationService.create(command);
        StockReservationResult replayed = reservationService.create(command);

        assertTrue(created.newlyCreated());
        assertFalse(replayed.newlyCreated());
        assertEquals(created.orderId(), replayed.orderId());
        assertEquals(created.createdAt(), replayed.createdAt());
        assertEquals(created.expiresAt(), replayed.expiresAt());
        assertEquals(1L, reservationCount(command.orderId()));
        assertEquals(18, stockQuantity(firstVariantId));
    }

    @Test
    void treatsDifferentLineOrdersAsIdenticalRetry() {
        UUID orderId = registerOrderId();
        StockReservationCommand first = new StockReservationCommand(
                orderId,
                List.of(
                        new StockReservationLine(firstVariantId, 2),
                        new StockReservationLine(secondVariantId, 3)
                )
        );
        StockReservationCommand reordered = new StockReservationCommand(
                orderId,
                List.of(
                        new StockReservationLine(secondVariantId, 3),
                        new StockReservationLine(firstVariantId, 2)
                )
        );

        StockReservationResult created = reservationService.create(first);
        StockReservationResult replayed = reservationService.create(reordered);

        assertFalse(replayed.newlyCreated());
        assertEquals(created.lines(), replayed.lines());
        assertEquals(1L, reservationCount(orderId));
    }

    @Test
    void treatsSplitAndAggregatedDuplicateLinesAsIdenticalRetry() {
        UUID orderId = registerOrderId();
        StockReservationCommand split = new StockReservationCommand(
                orderId,
                List.of(
                        new StockReservationLine(firstVariantId, 1),
                        new StockReservationLine(firstVariantId, 2)
                )
        );
        StockReservationCommand aggregated = new StockReservationCommand(
                orderId,
                List.of(new StockReservationLine(firstVariantId, 3))
        );

        StockReservationResult created = reservationService.create(split);
        StockReservationResult replayed = reservationService.create(aggregated);

        assertEquals(aggregated.lines(), created.lines());
        assertEquals(created.lines(), replayed.lines());
        assertFalse(replayed.newlyCreated());
        assertEquals(1L, reservationCount(orderId));
    }

    @Test
    void rejectsDifferentRequestForExistingOrderId() {
        UUID orderId = registerOrderId();
        StockReservationCommand initial = new StockReservationCommand(
                orderId,
                List.of(new StockReservationLine(firstVariantId, 2))
        );
        StockReservationCommand conflicting = new StockReservationCommand(
                orderId,
                List.of(new StockReservationLine(firstVariantId, 3))
        );

        reservationService.create(initial);
        Throwable failure = captureFailure(() -> reservationService.create(conflicting));

        assertInstanceOf(StockReservationRequestConflictException.class, failure);
        assertEquals(1L, reservationCount(orderId));
        assertEquals(
                fingerprintCalculator.calculate(initial),
                storedFingerprint(orderId)
        );
        assertEquals(18, stockQuantity(firstVariantId));
    }

    @Test
    void serializesConcurrentIdenticalCreations() throws Exception {
        UUID orderId = registerOrderId();
        StockReservationCommand command = new StockReservationCommand(
                orderId,
                List.of(new StockReservationLine(firstVariantId, 2))
        );

        List<CreationOutcome> outcomes = runConcurrently(command, command);

        assertEquals(2L, outcomes.stream().filter(outcome -> outcome.failure() == null).count());
        assertEquals(1L, outcomes.stream()
                .map(CreationOutcome::result)
                .filter(result -> result != null && result.newlyCreated())
                .count());
        assertEquals(1L, reservationCount(orderId));
        assertEquals(18, stockQuantity(firstVariantId));
    }

    @Test
    void rejectsOneOfTwoConcurrentDifferentCreations() throws Exception {
        UUID orderId = registerOrderId();
        StockReservationCommand first = new StockReservationCommand(
                orderId,
                List.of(new StockReservationLine(firstVariantId, 2))
        );
        StockReservationCommand second = new StockReservationCommand(
                orderId,
                List.of(new StockReservationLine(firstVariantId, 3))
        );

        List<CreationOutcome> outcomes = runConcurrently(first, second);
        List<CreationOutcome> successes = outcomes.stream()
                .filter(outcome -> outcome.failure() == null)
                .toList();
        List<Throwable> failures = outcomes.stream()
                .map(CreationOutcome::failure)
                .filter(failure -> failure != null)
                .toList();

        assertEquals(1, successes.size(), outcomes::toString);
        assertEquals(1, failures.size(), outcomes::toString);
        assertInstanceOf(StockReservationRequestConflictException.class, failures.getFirst());
        assertTrue(successes.getFirst().result().newlyCreated());
        assertEquals(1L, reservationCount(orderId));
        assertEquals(
                fingerprintCalculator.calculate(successes.getFirst().command()),
                storedFingerprint(orderId)
        );
    }

    private StockReservationCommand command(StockReservationLine... lines) {
        return new StockReservationCommand(registerOrderId(), List.of(lines));
    }

    private void insertVariant(UUID variantId, String sku) {
        jdbcTemplate.update(
                "INSERT INTO variants (variant_id, product_id, sku) VALUES (?, ?, ?)",
                variantId,
                productId,
                sku
        );
    }

    private UUID registerOrderId() {
        UUID orderId = UUID.randomUUID();
        orderIds.add(orderId);
        return orderId;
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

    private Throwable captureFailure(Callable<StockReservationResult> operation) {
        try {
            operation.call();
            return null;
        } catch (Exception exception) {
            return exception;
        }
    }

    private long reservationCount(UUID orderId) {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM stock_reservations WHERE order_id = ?",
                Long.class,
                orderId
        );
        return count.longValue();
    }

    private long reservationItemCount(UUID orderId) {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM stock_reservation_items WHERE order_id = ?",
                Long.class,
                orderId
        );
        return count.longValue();
    }

    private int stockQuantity(UUID variantId) {
        return jdbcTemplate.queryForObject(
                "SELECT quantity FROM variant_stocks WHERE variant_id = ?",
                Integer.class,
                variantId
        );
    }

    private String storedFingerprint(UUID orderId) {
        return jdbcTemplate.queryForObject(
                "SELECT request_fingerprint FROM stock_reservations WHERE order_id = ?",
                String.class,
                orderId
        );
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
