package fr.flowershop.productservice.integration.services;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.services.VariantPriceService;
import fr.flowershop.productservice.exceptions.VariantPriceAlreadyInitializedException;
import fr.flowershop.productservice.exceptions.VariantPriceConflictException;
import fr.flowershop.productservice.models.VariantPrice;
import fr.flowershop.productservice.repositories.VariantPriceRepository;
import fr.flowershop.productservice.services.VariantPriceService.VariantPriceResult;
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

import java.math.BigDecimal;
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
class VariantPriceServiceConcurrencyIntegrationTest extends PostgresTestSupport {

    private static final long TIMEOUT_SECONDS = 10;

    @Autowired
    private VariantPriceService variantPriceService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManager entityManager;

    @MockitoSpyBean
    private VariantPriceRepository variantPriceRepository;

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
                "INSERT INTO variants (variant_id, product_id, sku) VALUES (?, ?, 'PRICE-CONCURRENT')",
                variantId,
                productId
        );
    }

    @AfterEach
    void cleanUp() {
        jdbcTemplate.update("DELETE FROM variant_prices WHERE variant_id = ?", variantId);
        jdbcTemplate.update("DELETE FROM variants WHERE variant_id = ?", variantId);
        jdbcTemplate.update("DELETE FROM products WHERE product_id = ?", productId);
        jdbcTemplate.update("DELETE FROM vats WHERE vat_id = ?", vatId);
    }

    @Test
    void translatesConcurrentInitializationPrimaryKeyCollision() throws Exception {
        CyclicBarrier afterExistenceCheck = new CyclicBarrier(2);
        AtomicInteger completedExistenceChecks = new AtomicInteger();

        doAnswer(invocation -> {
            boolean exists = entityManager.find(VariantPrice.class, variantId) != null;
            completedExistenceChecks.incrementAndGet();
            afterExistenceCheck.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            return exists;
        }).when(variantPriceRepository).existsByVariantId(variantId);

        List<OperationOutcome> outcomes = runConcurrently(
                () -> initialize(new BigDecimal("7.00")),
                () -> initialize(new BigDecimal("11.00"))
        );

        OperationOutcome success = singleSuccess(outcomes);
        VariantPriceAlreadyInitializedException conflict = assertInstanceOf(
                VariantPriceAlreadyInitializedException.class,
                singleFailure(outcomes)
        );

        assertEquals(2, completedExistenceChecks.get());
        assertInstanceOf(DataIntegrityViolationException.class, conflict.getCause());
        assertEquals(1L, priceRowCount());
        assertEquals(success.requestedAmount(), storedAmount());
        assertEquals(0L, storedVersion());
    }

    @Test
    void translatesConcurrentOptimisticLockConflict() throws Exception {
        variantPriceService.initialize(variantId, new BigDecimal("5.00"));
        CyclicBarrier afterPriceLoad = new CyclicBarrier(2);
        AtomicInteger completedVersionLoads = new AtomicInteger();

        doAnswer(invocation -> {
            Optional<VariantPrice> price = Optional.ofNullable(entityManager.find(VariantPrice.class, variantId));
            completedVersionLoads.incrementAndGet();
            afterPriceLoad.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            return price;
        }).when(variantPriceRepository).findByVariantId(variantId);

        List<OperationOutcome> outcomes = runConcurrently(
                () -> update(new BigDecimal("8.00")),
                () -> update(new BigDecimal("13.00"))
        );

        OperationOutcome success = singleSuccess(outcomes);
        VariantPriceConflictException conflict = assertInstanceOf(
                VariantPriceConflictException.class,
                singleFailure(outcomes)
        );

        assertEquals(2, completedVersionLoads.get());
        assertInstanceOf(ObjectOptimisticLockingFailureException.class, conflict.getCause());
        assertEquals(success.requestedAmount(), storedAmount());
        assertEquals(1L, storedVersion());
    }

    @Test
    void rejectsNoOpUpdateThatBecomesStale() throws Exception {
        BigDecimal initialAmount = new BigDecimal("5.00");
        BigDecimal updatedAmount = new BigDecimal("8.00");
        variantPriceService.initialize(variantId, initialAmount);
        CyclicBarrier afterPriceLoad = new CyclicBarrier(2);
        CyclicBarrier afterWinningCommit = new CyclicBarrier(2);
        AtomicReference<Thread> noOpThread = new AtomicReference<>();

        doAnswer(invocation -> {
            Optional<VariantPrice> price = Optional.ofNullable(entityManager.find(VariantPrice.class, variantId));
            afterPriceLoad.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (Thread.currentThread() == noOpThread.get()) {
                afterWinningCommit.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            }
            return price;
        }).when(variantPriceRepository).findByVariantId(variantId);

        List<OperationOutcome> outcomes = runConcurrently(
                () -> {
                    noOpThread.set(Thread.currentThread());
                    return update(initialAmount);
                },
                () -> {
                    OperationOutcome outcome = update(updatedAmount);
                    afterWinningCommit.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
                    return outcome;
                }
        );

        OperationOutcome success = singleSuccess(outcomes);
        assertEquals(updatedAmount, success.requestedAmount());
        assertInstanceOf(VariantPriceConflictException.class, singleFailure(outcomes));
        assertEquals(updatedAmount, storedAmount());
        assertEquals(1L, storedVersion());
    }

    private OperationOutcome initialize(BigDecimal amountHt) {
        try {
            return OperationOutcome.success(amountHt, variantPriceService.initialize(variantId, amountHt));
        } catch (RuntimeException exception) {
            return OperationOutcome.failure(amountHt, exception);
        }
    }

    private OperationOutcome update(BigDecimal amountHt) {
        try {
            return OperationOutcome.success(amountHt, variantPriceService.update(variantId, amountHt, 0L));
        } catch (RuntimeException exception) {
            return OperationOutcome.failure(amountHt, exception);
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

    private long priceRowCount() {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM variant_prices WHERE variant_id = ?",
                Long.class,
                variantId
        );
        return count.longValue();
    }

    private BigDecimal storedAmount() {
        return jdbcTemplate.queryForObject(
                "SELECT amount_ht FROM variant_prices WHERE variant_id = ?",
                BigDecimal.class,
                variantId
        );
    }

    private long storedVersion() {
        Long version = jdbcTemplate.queryForObject(
                "SELECT version FROM variant_prices WHERE variant_id = ?",
                Long.class,
                variantId
        );
        return version.longValue();
    }

    private record OperationOutcome(
            BigDecimal requestedAmount,
            VariantPriceResult result,
            Throwable failure
    ) {
        private static OperationOutcome success(BigDecimal amount, VariantPriceResult result) {
            return new OperationOutcome(amount, result, null);
        }

        private static OperationOutcome failure(BigDecimal amount, Throwable failure) {
            return new OperationOutcome(amount, null, failure);
        }
    }
}
