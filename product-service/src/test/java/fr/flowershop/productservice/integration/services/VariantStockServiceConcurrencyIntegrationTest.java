package fr.flowershop.productservice.integration.services;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.services.VariantStockService;
import fr.flowershop.productservice.exceptions.VariantStockAlreadyInitializedException;
import fr.flowershop.productservice.exceptions.VariantStockConflictException;
import fr.flowershop.productservice.models.VariantStock;
import fr.flowershop.productservice.repositories.VariantStockRepository;
import fr.flowershop.productservice.services.VariantStockService.VariantStockResult;
import fr.flowershop.productservice.support.PostgresTestSupport;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.security.concurrent.DelegatingSecurityContextCallable;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doAnswer;

@SpringBootTest
@WithMockUser(roles = "ADMIN")
@Tag("integration")
class VariantStockServiceConcurrencyIntegrationTest extends PostgresTestSupport {

    private static final long TIMEOUT_SECONDS = 10;

    @Autowired
    private VariantStockService variantStockService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManager entityManager;

    @MockitoSpyBean
    private VariantStockRepository variantStockRepository;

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
                "INSERT INTO variants (variant_id, product_id, sku) VALUES (?, ?, 'STOCK-CONCURRENT')",
                variantId,
                productId
        );
    }

    @AfterEach
    void cleanUp() {
        jdbcTemplate.update("DELETE FROM variant_stocks WHERE variant_id = ?", variantId);
        jdbcTemplate.update("DELETE FROM variants WHERE variant_id = ?", variantId);
        jdbcTemplate.update("DELETE FROM products WHERE product_id = ?", productId);
        jdbcTemplate.update("DELETE FROM vats WHERE vat_id = ?", vatId);
    }

    @Test
    void translatesConcurrentInitializationPrimaryKeyCollision() throws Exception {
        CyclicBarrier afterExistenceCheck = new CyclicBarrier(2);
        AtomicInteger completedExistenceChecks = new AtomicInteger();

        doAnswer(invocation -> {
            boolean exists = entityManager.find(VariantStock.class, variantId) != null;
            completedExistenceChecks.incrementAndGet();
            afterExistenceCheck.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            return exists;
        }).when(variantStockRepository).existsByVariantId(variantId);

        List<OperationOutcome> outcomes = runConcurrently(
                () -> initialize(7),
                () -> initialize(11)
        );

        OperationOutcome success = singleSuccess(outcomes);
        Throwable failure = singleFailure(outcomes);
        VariantStockAlreadyInitializedException conflict = assertInstanceOf(
                VariantStockAlreadyInitializedException.class,
                failure
        );

        assertEquals(2, completedExistenceChecks.get());
        assertInstanceOf(DataIntegrityViolationException.class, conflict.getCause());
        assertEquals(1L, stockRowCount());
        assertEquals(success.requestedQuantity(), storedQuantity());
        assertEquals(0L, storedVersion());
    }

    @Test
    void translatesConcurrentOptimisticLockConflict() throws Exception {
        variantStockService.initialize(variantId, 5);

        CyclicBarrier afterStockLoad = new CyclicBarrier(2);
        AtomicInteger completedVersionLoads = new AtomicInteger();

        doAnswer(invocation -> {
            Optional<VariantStock> stock = Optional.ofNullable(
                    entityManager.find(VariantStock.class, variantId)
            );
            completedVersionLoads.incrementAndGet();
            afterStockLoad.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            return stock;
        }).when(variantStockRepository).findByVariantId(variantId);

        List<OperationOutcome> outcomes = runConcurrently(
                () -> update(8),
                () -> update(13)
        );

        OperationOutcome success = singleSuccess(outcomes);
        Throwable failure = singleFailure(outcomes);
        VariantStockConflictException conflict = assertInstanceOf(
                VariantStockConflictException.class,
                failure
        );

        assertEquals(2, completedVersionLoads.get());
        assertInstanceOf(ObjectOptimisticLockingFailureException.class, conflict.getCause());
        assertEquals(1L, stockRowCount());
        assertEquals(success.requestedQuantity(), storedQuantity());
        assertEquals(1L, storedVersion());
    }

    @Test
    void rejectsNoOpUpdateThatBecomesStale() throws Exception {
        int initialQuantity = 5;
        int updatedQuantity = 8;
        variantStockService.initialize(variantId, initialQuantity);

        CyclicBarrier afterStockLoad = new CyclicBarrier(2);
        CyclicBarrier afterWinningCommit = new CyclicBarrier(2);
        AtomicReference<Thread> noOpThread = new AtomicReference<>();

        doAnswer(invocation -> {
            Optional<VariantStock> stock = Optional.ofNullable(
                    entityManager.find(VariantStock.class, variantId)
            );
            afterStockLoad.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (Thread.currentThread() == noOpThread.get()) {
                afterWinningCommit.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            }
            return stock;
        }).when(variantStockRepository).findByVariantId(variantId);

        List<OperationOutcome> outcomes = runConcurrently(
                () -> {
                    noOpThread.set(Thread.currentThread());
                    return update(initialQuantity);
                },
                () -> {
                    OperationOutcome outcome = update(updatedQuantity);
                    afterWinningCommit.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
                    return outcome;
                }
        );

        OperationOutcome success = singleSuccess(outcomes);
        Throwable failure = singleFailure(outcomes);

        assertEquals(updatedQuantity, success.requestedQuantity());
        assertInstanceOf(VariantStockConflictException.class, failure);
        assertEquals(updatedQuantity, storedQuantity());
        assertEquals(1L, storedVersion());
    }

    private OperationOutcome initialize(int quantity) {
        try {
            VariantStockResult result = variantStockService.initialize(variantId, quantity);
            return OperationOutcome.success(quantity, result);
        } catch (RuntimeException exception) {
            return OperationOutcome.failure(quantity, exception);
        }
    }

    private OperationOutcome update(int quantity) {
        try {
            VariantStockResult result = variantStockService.update(variantId, quantity, 0L);
            return OperationOutcome.success(quantity, result);
        } catch (RuntimeException exception) {
            return OperationOutcome.failure(quantity, exception);
        }
    }

    private List<OperationOutcome> runConcurrently(
            Callable<OperationOutcome> first,
            Callable<OperationOutcome> second
    ) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            SecurityContext context = SecurityContextHolder.getContext();

            Future<OperationOutcome> firstFuture = executor.submit(new DelegatingSecurityContextCallable<>(first, context));
            Future<OperationOutcome> secondFuture = executor.submit(new DelegatingSecurityContextCallable<>(second, context));

            return List.of(
                    firstFuture.get(TIMEOUT_SECONDS, TimeUnit.SECONDS),
                    secondFuture.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            );
        } finally {
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(TIMEOUT_SECONDS, TimeUnit.SECONDS));
        }
    }

    private OperationOutcome singleSuccess(List<OperationOutcome> outcomes) {
        List<OperationOutcome> successes = outcomes.stream()
                .filter(outcome -> outcome.failure() == null)
                .toList();

        assertEquals(1, successes.size(), outcomes::toString);
        return successes.getFirst();
    }

    private Throwable singleFailure(List<OperationOutcome> outcomes) {
        List<Throwable> failures = outcomes.stream()
                .map(OperationOutcome::failure)
                .filter(failure -> failure != null)
                .toList();

        assertEquals(1, failures.size(), outcomes::toString);
        return failures.getFirst();
    }

    private long stockRowCount() {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM variant_stocks WHERE variant_id = ?",
                Long.class,
                variantId
        );
        return count.longValue();
    }

    private int storedQuantity() {
        return jdbcTemplate.queryForObject(
                "SELECT quantity FROM variant_stocks WHERE variant_id = ?",
                Integer.class,
                variantId
        );
    }

    private long storedVersion() {
        Long version = jdbcTemplate.queryForObject(
                "SELECT version FROM variant_stocks WHERE variant_id = ?",
                Long.class,
                variantId
        );
        return version.longValue();
    }

    private record OperationOutcome(
            int requestedQuantity,
            VariantStockResult result,
            Throwable failure
    ) {

        private static OperationOutcome success(int quantity, VariantStockResult result) {
            return new OperationOutcome(quantity, result, null);
        }

        private static OperationOutcome failure(int quantity, Throwable failure) {
            return new OperationOutcome(quantity, null, failure);
        }
    }
}
