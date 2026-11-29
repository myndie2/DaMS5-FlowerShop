package fr.flowershop.productservice.integration.services;

import fr.flowershop.productservice.dto.ProductCategoriesUpdateRequest;
import fr.flowershop.productservice.dto.ProductVatUpdateRequest;
import fr.flowershop.productservice.exceptions.ProductVersionConflictException;
import fr.flowershop.productservice.services.CategoryService;
import fr.flowershop.productservice.services.ProductService;
import fr.flowershop.productservice.support.PostgresTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@Tag("integration")
class ProductMutationConcurrencyIntegrationTest extends PostgresTestSupport {
    @Autowired private ProductService service;
    @Autowired private CategoryService categories;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlatformTransactionManager transactionManager;

    private final UUID product = UUID.randomUUID();
    private final UUID variant = UUID.randomUUID();
    private final UUID category = UUID.randomUUID();
    private final UUID originalVat = UUID.randomUUID();
    private final UUID newVat = UUID.randomUUID();
    private static final UUID FRENCH = UUID.fromString("00000000-0000-4000-8000-000000000001");

    enum Scenario {
        DELETE_FIRST, VAT_BEFORE_DELETE, VAT_BEFORE_ACTIVATION, VAT_BEFORE_DEACTIVATION
    }

    @ParameterizedTest
    @EnumSource(Scenario.class)
    void serializesProductMutationsAndPreservesRelatedRows(Scenario scenario) throws Exception {
        boolean deleting = scenario == Scenario.DELETE_FIRST || scenario == Scenario.VAT_BEFORE_DELETE;
        createFixtures(scenario != Scenario.VAT_BEFORE_ACTIVATION);
        BooleanSupplier vat = () -> service.updateVat(product, new ProductVatUpdateRequest(newVat));
        BooleanSupplier other = deleting ? () -> service.delete(product)
                : () -> service.setActive(product, scenario == Scenario.VAT_BEFORE_ACTIVATION);
        boolean deleteFirst = scenario == Scenario.DELETE_FIRST;
        BooleanSupplier first = deleteFirst ? other : vat;
        BooleanSupplier second = deleteFirst ? vat : other;
        assertEquals(!deleteFirst, race(first, second));

        var saved = jdbc.queryForMap("select active, deleted_at, vat_id from products where product_id = ?", product);
        assertEquals(scenario == Scenario.VAT_BEFORE_ACTIVATION, saved.get("active"));
        assertEquals(deleteFirst ? originalVat : newVat, saved.get("vat_id"));
        var savedVariant = jdbc.queryForMap("select active, deleted_at, product_id from variants where variant_id = ?", variant);
        assertEquals(product, savedVariant.get("product_id"));
        assertEquals(!deleting, savedVariant.get("active"));
        assertEquals(deleting, saved.get("deleted_at") != null);
        assertEquals(saved.get("deleted_at"), savedVariant.get("deleted_at"));
        assertEquals(List.of("Rose"), jdbc.queryForList(
                "select name from product_translations where product_id = ?", String.class, product));
        assertEquals(List.of("Description"), jdbc.queryForList(
                "select description from product_translations where product_id = ?", String.class, product));
        assertEquals(List.of(category), jdbc.queryForList(
                "select category_id from product_categories where product_id = ?", UUID.class, product));
    }

    @org.junit.jupiter.api.Test
    void attachBeforeRetirementIsDetached() throws Exception {
        createFixtures(true);
        assertTrue(race(() -> service.updateCategories(product, new ProductCategoriesUpdateRequest(List.of(category))),
                () -> categories.delete(category)));
        assertRetiredCategory();
    }

    @org.junit.jupiter.api.Test
    void retirementBeforeAttachmentRejectsTheWaitingTransaction() {
        createFixtures(true);
        var failure = assertThrows(ExecutionException.class, () -> race(() -> categories.delete(category),
                () -> service.updateCategories(product, new ProductCategoriesUpdateRequest(List.of(category)))));
        assertInstanceOf(IllegalArgumentException.class, failure.getCause());
        assertRetiredCategory();
    }

    @org.junit.jupiter.api.Test
    void concurrentActivationCannotResurrectARetiredCategory() throws Exception {
        createFixtures(true);
        assertFalse(race(() -> categories.delete(category), () -> categories.setActive(category, true)));
        assertRetiredCategory();
    }

    @org.junit.jupiter.api.Test
    void concurrentAssociationReplacementsSerialize() throws Exception {
        createFixtures(true);
        assertTrue(race(() -> service.updateCategories(product, new ProductCategoriesUpdateRequest(List.of())),
                () -> service.updateCategories(product, new ProductCategoriesUpdateRequest(List.of(category)))));
        assertEquals(List.of(category), jdbc.queryForList(
                "select category_id from product_categories where product_id = ?", UUID.class, product));
    }

    @org.junit.jupiter.api.Test
    void rejectsAConcurrentMutationWithAnObsoleteProductVersion() {
        createFixtures(true);
        var failure = assertThrows(ExecutionException.class, () -> race(
                () -> service.updateVat(product, new ProductVatUpdateRequest(newVat), 0L),
                () -> service.setActive(product, false, 0L)));
        assertInstanceOf(ProductVersionConflictException.class, failure.getCause());
        var row = jdbc.queryForMap("SELECT active, vat_id, version FROM products WHERE product_id = ?", product);
        assertEquals(true, row.get("active"));
        assertEquals(newVat, row.get("vat_id"));
        assertEquals(1L, row.get("version"));
    }

    private void assertRetiredCategory() {
        assertEquals(false, jdbc.queryForObject("select active from categories where category_id = ?",
                Boolean.class, category));
        assertNotNull(jdbc.queryForMap("select deleted_at from categories where category_id = ?", category)
                .get("deleted_at"));
        assertTrue(jdbc.queryForList("select product_id from product_categories where category_id = ?",
                UUID.class, category).isEmpty());
    }

    private boolean race(BooleanSupplier first, BooleanSupplier second) throws Exception {
        var waitingPid = new CompletableFuture<Integer>();

        try (var executor = Executors.newSingleThreadExecutor()) {
            var tx = new TransactionTemplate(transactionManager);
            tx.setTimeout(20);
            var waiting = asAdmin(() -> tx.execute(status -> {
                assertTrue(first.getAsBoolean());
                int holderPid = jdbc.queryForObject("select pg_backend_pid()", Integer.class);
                var worker = executor.submit(() -> asAdmin(() -> tx.execute(otherStatus -> {
                    waitingPid.complete(jdbc.queryForObject("select pg_backend_pid()", Integer.class));
                    return second.getAsBoolean();
                })));
                assertWaitingOn(holderPid, waitingPid.orTimeout(5, TimeUnit.SECONDS).join());
                return worker;
            }));
            assertNotNull(waiting);
            return waiting.get(20, TimeUnit.SECONDS);
        }

    }

    private void assertWaitingOn(int holderPid, int waitingPid) {
        Instant deadline = Instant.now().plusSeconds(5);
        do {
            // The first transaction keeps its own connection. No third connection is needed.
            if (Boolean.TRUE.equals(jdbc.queryForObject(
                    "select ? = any(pg_blocking_pids(?))", Boolean.class, holderPid, waitingPid))) {
                return;
            }
            java.util.concurrent.locks.LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(20));
        } while (Instant.now().isBefore(deadline));
        throw new AssertionError("PostgreSQL did not report the second transaction waiting for the first");
    }

    private static <T> T asAdmin(java.util.function.Supplier<T> call) {
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken("admin", null,
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
        SecurityContextHolder.setContext(context);
        try {
            return call.get();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private void createFixtures(boolean active) {
        jdbc.update("insert into vats (vat_id, label, country, rate) values (?, 'Original', 'FR', 20)", originalVat);
        jdbc.update("insert into vats (vat_id, label, country, rate) values (?, 'New', 'FR', 5.5)", newVat);
        jdbc.update("insert into categories (category_id) values (?)", category);
        jdbc.update("insert into products (product_id, vat_id, active) values (?, ?, ?)", product, originalVat, active);
        jdbc.update("insert into variants (variant_id, product_id, sku, active) values (?, ?, ?, true)",
                variant, product, variant.toString().toUpperCase(java.util.Locale.ROOT));
        jdbc.update("insert into product_translations (product_id, language_id, name, description) values (?, ?, 'Rose', 'Description')",
                product, FRENCH);
        jdbc.update("insert into product_categories (product_id, category_id) values (?, ?)", product, category);
    }

    @AfterEach
    void removeFixtures() {
        jdbc.update("delete from variants where variant_id = ?", variant);
        jdbc.update("delete from product_categories where product_id = ?", product);
        jdbc.update("delete from product_translations where product_id = ?", product);
        jdbc.update("delete from products where product_id = ?", product);
        jdbc.update("delete from categories where category_id = ?", category);
        jdbc.update("delete from vats where vat_id in (?, ?)", originalVat, newVat);
    }
}
