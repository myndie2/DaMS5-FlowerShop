package fr.flowershop.productservice.integration.repositories;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.repositories.VariantStockRepository;
import fr.flowershop.productservice.repositories.StockReservationRepository;
import fr.flowershop.productservice.repositories.StockReservationItemRepository;
import fr.flowershop.productservice.models.StockReservation;
import fr.flowershop.productservice.models.StockReservationItem;
import fr.flowershop.productservice.models.StockReservationStatus;
import fr.flowershop.productservice.models.VariantStock;
import fr.flowershop.productservice.support.PostgresTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@Tag("integration")
class StockReservationRepositoriesIntegrationTest extends PostgresTestSupport {

    private static final String FINGERPRINT = "b".repeat(64);
    private static final Instant REFERENCE_TIME =
            Instant.parse("2026-11-18T12:00:00Z");
    private static final long TIMEOUT_SECONDS = 10;

    @Autowired
    private StockReservationRepository reservationRepository;

    @Autowired
    private StockReservationItemRepository itemRepository;

    @Autowired
    private VariantStockRepository variantStockRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private UUID vatId;
    private UUID productId;
    private List<UUID> variantIds;
    private List<UUID> reservationIds;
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

        variantIds = new ArrayList<>();
        reservationIds = new ArrayList<>();

        for (int index = 0; index < 3; index++) {
            UUID variantId = UUID.randomUUID();
            variantIds.add(variantId);
            jdbcTemplate.update(
                    "INSERT INTO variants (variant_id, product_id, sku) VALUES (?, ?, ?)",
                    variantId,
                    productId,
                    "RESERVATION-LOCK-" + variantId.toString().substring(0, 8).toUpperCase()
            );
            jdbcTemplate.update(
                    "INSERT INTO variant_stocks (variant_id, quantity) VALUES (?, ?)",
                    variantId,
                    10 + index
            );
        }

        transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @AfterEach
    void cleanUp() {
        for (UUID orderId : reservationIds) {
            jdbcTemplate.update(
                    "DELETE FROM stock_reservation_items WHERE order_id = ?",
                    orderId
            );
            jdbcTemplate.update(
                    "DELETE FROM stock_reservations WHERE order_id = ?",
                    orderId
            );
        }

        for (UUID variantId : variantIds) {
            jdbcTemplate.update("DELETE FROM variant_stocks WHERE variant_id = ?", variantId);
            jdbcTemplate.update("DELETE FROM variants WHERE variant_id = ?", variantId);
        }

        jdbcTemplate.update("DELETE FROM products WHERE product_id = ?", productId);
        jdbcTemplate.update("DELETE FROM vats WHERE vat_id = ?", vatId);
    }

    @Test
    void findsReservationByOrderId() {
        StockReservation reservation = createReservedReservation(
                REFERENCE_TIME.minusSeconds(60),
                REFERENCE_TIME.plusSeconds(600)
        );

        StockReservation found = reservationRepository
                .findByOrderId(reservation.getOrderId())
                .orElseThrow();

        assertEquals(reservation.getOrderId(), found.getOrderId());
        assertEquals(StockReservationStatus.RESERVED, found.getStatus());
    }

    @Test
    void locksReservationWithPessimisticWrite() throws Exception {
        StockReservation reservation = createReservedReservation(
                REFERENCE_TIME.minusSeconds(60),
                REFERENCE_TIME.plusSeconds(600)
        );
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService executor = Executors.newSingleThreadExecutor();

        Future<UUID> holder = executor.submit(() -> transactionTemplate.execute(status -> {
            StockReservation found = reservationRepository
                    .findByOrderIdForUpdate(reservation.getOrderId())
                    .orElseThrow();
            locked.countDown();
            await(release);
            return found.getOrderId();
        }));

        try {
            assertTrue(locked.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));

            DataAccessException exception = assertThrows(DataAccessException.class, () ->
                    transactionTemplate.execute(status -> jdbcTemplate.queryForObject(
                            "SELECT order_id FROM stock_reservations WHERE order_id = ? FOR UPDATE NOWAIT",
                            UUID.class,
                            reservation.getOrderId()
                    ))
            );
            assertSqlState(exception, "55P03");
        } finally {
            release.countDown();
            assertEquals(reservation.getOrderId(), holder.get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
            shutdown(executor);
        }
    }

    @Test
    void findsReservationItemsByOrderAndVariant() {
        StockReservation firstReservation = createReservedReservation(
                REFERENCE_TIME.minusSeconds(60),
                REFERENCE_TIME.plusSeconds(600)
        );
        StockReservation secondReservation = createReservedReservation(
                REFERENCE_TIME.minusSeconds(30),
                REFERENCE_TIME.plusSeconds(900)
        );

        itemRepository.saveAllAndFlush(List.of(
                new StockReservationItem(firstReservation.getOrderId(), variantIds.get(2), 3),
                new StockReservationItem(firstReservation.getOrderId(), variantIds.get(0), 1),
                new StockReservationItem(secondReservation.getOrderId(), variantIds.get(0), 2)
        ));

        List<StockReservationItem> firstItems = itemRepository
                .findAllByIdOrderIdOrderByIdVariantIdAsc(firstReservation.getOrderId());
        List<StockReservationItem> variantItems = itemRepository
                .findAllByIdVariantIdOrderByIdOrderIdAsc(variantIds.get(0));

        List<UUID> expectedVariantOrder = List.of(variantIds.get(2), variantIds.get(0))
                .stream()
                .sorted(Comparator.comparing(UUID::toString))
                .toList();

        assertThat(firstItems)
                .extracting(item -> item.getId().getVariantId())
                .containsExactlyElementsOf(expectedVariantOrder);
        assertThat(variantItems)
                .extracting(item -> item.getId().getOrderId())
                .containsExactlyInAnyOrder(
                        firstReservation.getOrderId(),
                        secondReservation.getOrderId()
                );
    }

    @Test
    void loadsVariantStocksInDeterministicOrder() {
        List<UUID> requestedIds = List.of(
                variantIds.get(2),
                variantIds.get(0),
                variantIds.get(1)
        );
        List<UUID> expectedOrder = requestedIds.stream()
                .sorted(Comparator.comparing(UUID::toString))
                .toList();

        List<VariantStock> stocks = transactionTemplate.execute(status ->
                variantStockRepository.findAllByVariantIdInForUpdate(requestedIds)
        );

        assertThat(stocks)
                .extracting(VariantStock::getVariantId)
                .containsExactlyElementsOf(expectedOrder);
    }

    @Test
    void locksSelectedVariantStocksWithPessimisticWrite() throws Exception {
        UUID lockedVariantId = variantIds.getFirst();
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService executor = Executors.newSingleThreadExecutor();

        Future<List<UUID>> holder = executor.submit(() -> transactionTemplate.execute(status -> {
            List<UUID> ids = variantStockRepository
                    .findAllByVariantIdInForUpdate(List.of(lockedVariantId))
                    .stream()
                    .map(VariantStock::getVariantId)
                    .toList();
            locked.countDown();
            await(release);
            return ids;
        }));

        try {
            assertTrue(locked.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));

            DataAccessException exception = assertThrows(DataAccessException.class, () ->
                    transactionTemplate.execute(status -> jdbcTemplate.queryForObject(
                            "SELECT variant_id FROM variant_stocks WHERE variant_id = ? FOR UPDATE NOWAIT",
                            UUID.class,
                            lockedVariantId
                    ))
            );
            assertSqlState(exception, "55P03");
        } finally {
            release.countDown();
            assertThat(holder.get(TIMEOUT_SECONDS, TimeUnit.SECONDS))
                    .containsExactly(lockedVariantId);
            shutdown(executor);
        }
    }

    @Test
    void findsOnlyExpiredReservedReservationsInOrder() {
        StockReservation oldest = createReservedReservation(
                REFERENCE_TIME.minusSeconds(1200),
                REFERENCE_TIME.minusSeconds(600)
        );
        StockReservation newest = createReservedReservation(
                REFERENCE_TIME.minusSeconds(600),
                REFERENCE_TIME.minusSeconds(60)
        );
        createReservedReservation(
                REFERENCE_TIME.minusSeconds(60),
                REFERENCE_TIME.plusSeconds(600)
        );
        createConfirmedReservation(
                REFERENCE_TIME.minusSeconds(1200),
                REFERENCE_TIME.minusSeconds(300)
        );

        List<StockReservation> expired = reservationRepository
                .findExpiredReserved(REFERENCE_TIME);

        assertThat(expired)
                .extracting(StockReservation::getOrderId)
                .containsExactly(oldest.getOrderId(), newest.getOrderId());
    }

    @Test
    void skipsExpiredReservationLockedByAnotherTransaction() throws Exception {
        StockReservation first = createReservedReservation(
                REFERENCE_TIME.minusSeconds(1200),
                REFERENCE_TIME.minusSeconds(600)
        );
        StockReservation second = createReservedReservation(
                REFERENCE_TIME.minusSeconds(600),
                REFERENCE_TIME.minusSeconds(60)
        );
        CountDownLatch firstLocked = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        ExecutorService executor = Executors.newSingleThreadExecutor();

        Future<List<UUID>> firstBatch = executor.submit(() ->
                transactionTemplate.execute(status -> {
                    List<UUID> ids = reservationRepository
                            .findExpiredReservedForUpdate(REFERENCE_TIME, 1)
                            .stream()
                            .map(StockReservation::getOrderId)
                            .toList();
                    firstLocked.countDown();
                    await(releaseFirst);
                    return ids;
                })
        );

        try {
            assertTrue(firstLocked.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));

            List<UUID> secondBatch = transactionTemplate.execute(status ->
                    reservationRepository
                            .findExpiredReservedForUpdate(REFERENCE_TIME, 10)
                            .stream()
                            .map(StockReservation::getOrderId)
                            .toList()
            );

            assertThat(secondBatch).containsExactly(second.getOrderId());
        } finally {
            releaseFirst.countDown();
            assertThat(firstBatch.get(TIMEOUT_SECONDS, TimeUnit.SECONDS))
                    .containsExactly(first.getOrderId());
            shutdown(executor);
        }
    }

    private StockReservation createReservedReservation(Instant createdAt, Instant expiresAt) {
        return createReservation(
                StockReservationStatus.RESERVED,
                createdAt,
                expiresAt,
                null
        );
    }

    private StockReservation createConfirmedReservation(Instant createdAt, Instant expiresAt) {
        return createReservation(
                StockReservationStatus.CONFIRMED,
                createdAt,
                expiresAt,
                createdAt.plusSeconds(60)
        );
    }

    private StockReservation createReservation(
            StockReservationStatus status,
            Instant createdAt,
            Instant expiresAt,
            Instant confirmedAt
    ) {
        UUID orderId = UUID.randomUUID();
        reservationIds.add(orderId);
        StockReservation reservation = new StockReservation(
                orderId,
                status,
                FINGERPRINT,
                createdAt,
                expiresAt,
                confirmedAt == null ? createdAt : confirmedAt
        );

        if (confirmedAt != null) {
            reservation.setConfirmedAt(confirmedAt);
        }

        return reservationRepository.saveAndFlush(reservation);
    }

    private void await(CountDownLatch latch) {
        try {
            if (!latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timed out while waiting for concurrent test operation");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Concurrent test operation was interrupted", exception);
        }
    }

    private void shutdown(ExecutorService executor) throws InterruptedException {
        executor.shutdownNow();
        assertTrue(executor.awaitTermination(TIMEOUT_SECONDS, TimeUnit.SECONDS));
    }

    private void assertSqlState(Throwable throwable, String expectedSqlState) {
        Throwable current = throwable;

        while (current != null) {
            if (current instanceof SQLException sqlException) {
                assertEquals(expectedSqlState, sqlException.getSQLState());
                return;
            }
            current = current.getCause();
        }

        throw new AssertionError("Expected a SQLException in the cause chain", throwable);
    }
}
