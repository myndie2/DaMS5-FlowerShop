package fr.flowershop.productservice.integration.services;

import fr.flowershop.productservice.services.StockReconciliationCommand;
import fr.flowershop.productservice.services.StockReconciliationResult;
import fr.flowershop.productservice.services.StockReservationCommand;
import fr.flowershop.productservice.services.StockReservationLine;
import fr.flowershop.productservice.services.StockReservationService;
import org.junit.jupiter.api.Tag;

import fr.flowershop.productservice.exceptions.StockReservationRequestConflictException;
import fr.flowershop.productservice.services.StockReconciliationCommand.Target;
import fr.flowershop.productservice.services.StockReconciliationResult.Code;
import fr.flowershop.productservice.services.StockReconciliationResult.Result;
import fr.flowershop.productservice.support.PostgresTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Tag("integration")
class StockReconciliationIntegrationTest extends PostgresTestSupport {
    private static final Instant NOW = Instant.parse("2026-11-21T12:00:00Z");
    private static final Instant DEADLINE = NOW.plusSeconds(1800);
    @Autowired private StockReservationService service;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private MockMvc http;
    @MockitoBean private Clock stockReservationClock;
    private UUID vat;
    private UUID product;
    private UUID variant;
    private UUID order;

    @BeforeEach
    void setup() {
        when(stockReservationClock.instant()).thenReturn(NOW);
        vat = UUID.randomUUID();
        product = UUID.randomUUID();
        variant = UUID.randomUUID();
        order = UUID.randomUUID();
        jdbc.update("INSERT INTO vats (vat_id, label, rate, country) VALUES (?, 'Test', 20, 'FR')", vat);
        jdbc.update("INSERT INTO products (product_id, vat_id, active) VALUES (?, ?, true)", product, vat);
        jdbc.update("INSERT INTO variants (variant_id, product_id, sku) VALUES (?, ?, ?)",
                variant, product, variant.toString().toUpperCase());
        jdbc.update("INSERT INTO variant_stocks (variant_id, quantity) VALUES (?, 10)", variant);
    }

    @AfterEach
    void cleanup() {
        jdbc.update("DELETE FROM stock_reservation_items WHERE order_id = ?", order);
        jdbc.update("DELETE FROM stock_reservations WHERE order_id = ?", order);
        jdbc.update("DELETE FROM stock_reconciliation_commands WHERE order_id = ?", order);
        jdbc.update("DELETE FROM variant_stocks WHERE variant_id = ?", variant);
        jdbc.update("DELETE FROM variants WHERE variant_id = ?", variant);
        jdbc.update("DELETE FROM products WHERE product_id = ?", product);
        jdbc.update("DELETE FROM vats WHERE vat_id = ?", vat);
    }

    @Test
    void reservesAndReplaysAfterLostResponseWithoutDoubleDebit() {
        assertEquals(Result.APPLIED, reconcile(0, Target.RESERVED).result());
        // First response can be discarded after the committed service call.
        assertEquals(Result.APPLIED, reconcile(0, Target.RESERVED).result());
        assertEquals(8, quantity());
        assertEquals(DEADLINE, reconcile(0, Target.RESERVED).expiresAt());
        assertEquals(1L, jdbc.queryForObject(
                "SELECT COUNT(*) FROM stock_reservations WHERE order_id = ?", Long.class, order));
    }

    @Test
    void rejectsDifferentContentAndKeepsAcceptedGeneration() {
        reconcile(0, Target.RESERVED);
        var changed = new StockReconciliationCommand(order, 0, Target.RESERVED, DEADLINE,
                List.of(new StockReservationLine(variant, 3)));
        assertEquals(Code.IDEMPOTENCY_CONFLICT, service.reconcile(changed).code());
        assertEquals(8, quantity());
    }

    @Test
    void confirmsNewGenerationAndRejectsReleaseOfConfirmedStock() {
        reconcile(0, Target.RESERVED);
        assertEquals(Result.APPLIED, reconcile(1, Target.CONFIRMED).result());
        assertEquals(Result.APPLIED, reconcile(1, Target.CONFIRMED).result());
        assertEquals(Code.STALE_GENERATION, reconcile(0, Target.RESERVED).code());
        assertEquals(Code.ALREADY_CONFIRMED, reconcile(2, Target.RELEASED).code());
        when(stockReservationClock.instant()).thenReturn(DEADLINE);
        service.expireBatch(100);
        assertEquals(8, quantity());
    }

    @Test
    void releasesOnceAndCannotReactivateTerminalReservation() {
        reconcile(0, Target.RESERVED);
        assertEquals(Result.APPLIED, reconcile(1, Target.RELEASED).result());
        assertEquals(Result.APPLIED, reconcile(1, Target.RELEASED).result());
        assertEquals(Code.RESERVATION_TERMINAL, reconcile(2, Target.RESERVED).code());
        assertEquals(10, quantity());
    }

    @Test
    void earlyReleaseFencesLateReservationAndHistoricalRoutes() {
        assertEquals(Result.APPLIED, reconcile(1, Target.RELEASED).result());
        assertEquals(Code.STALE_GENERATION, reconcile(0, Target.RESERVED).code());
        assertEquals(Code.RESERVATION_TERMINAL, reconcile(2, Target.RESERVED).code());
        assertEquals(0L, jdbc.queryForObject(
                "SELECT COUNT(*) FROM stock_reservations WHERE order_id = ?", Long.class, order));
        assertThrows(StockReservationRequestConflictException.class,
                () -> service.create(new StockReservationCommand(order, lines())));
        assertThrows(StockReservationRequestConflictException.class, () -> service.confirm(order));
        assertThrows(StockReservationRequestConflictException.class, () -> service.release(order));
        assertEquals(10, quantity());
    }

    @Test
    void historicalReservationCannotBeAdoptedSilently() {
        service.create(new StockReservationCommand(order, lines()));
        assertEquals(Code.IDEMPOTENCY_CONFLICT, reconcile(0, Target.RESERVED).code());
        assertEquals(8, quantity());
        service.release(order);
        assertEquals(10, quantity());
    }

    @Test
    void expiresAtExactDeadlineAndNeverRestoresTwice() {
        reconcile(0, Target.RESERVED);
        when(stockReservationClock.instant()).thenReturn(DEADLINE);
        assertEquals(Code.RESERVATION_EXPIRED, reconcile(1, Target.CONFIRMED).code());
        assertEquals(Code.RESERVATION_EXPIRED, reconcile(0, Target.RESERVED).code());
        assertEquals(Code.RESERVATION_EXPIRED, reconcile(2, Target.RESERVED).code());
        assertEquals(Result.APPLIED, reconcile(2, Target.RELEASED).result());
        service.expireBatch(100);
        assertEquals(10, quantity());
    }

    @Test
    void insufficientStockIsDurableAndReleaseIsHarmless() {
        jdbc.update("UPDATE variant_stocks SET quantity = 1 WHERE variant_id = ?", variant);
        assertEquals(Result.INSUFFICIENT_STOCK, reconcile(0, Target.RESERVED).result());
        jdbc.update("UPDATE variant_stocks SET quantity = 10 WHERE variant_id = ?", variant);
        assertEquals(Result.INSUFFICIENT_STOCK, reconcile(0, Target.RESERVED).result());
        assertEquals(Result.APPLIED, reconcile(1, Target.RELEASED).result());
        assertEquals(10, quantity());
    }

    @Test
    void twoConcurrentGenerationsCannotRestoreAnOlderReservation() throws Exception {
        race(Target.RESERVED, 0, Target.RELEASED, 1);
        assertEquals(Result.APPLIED, reconcile(1, Target.RELEASED).result());
        assertEquals(Code.STALE_GENERATION, reconcile(0, Target.RESERVED).code());
        assertEquals(10, quantity());
    }

    @Test
    void confirmationAndReleaseAreSerialized() throws Exception {
        reconcile(0, Target.RESERVED);
        race(Target.CONFIRMED, 1, Target.RELEASED, 2);
        String state = jdbc.queryForObject(
                "SELECT status FROM stock_reservations WHERE order_id = ?", String.class, order);
        assertTrue("CONFIRMED".equals(state) || "RELEASED".equals(state));
        assertEquals("CONFIRMED".equals(state) ? 8 : 10, quantity());
    }

    @Test
    void httpUsesTechnicalAuthorizationAndStructuredResults() throws Exception {
        String path = "/internal/stock-reservations/" + order + "/reconcile";
        String body = """
                {"generation":0,"target":"RESERVED","expiresAt":"2026-11-21T12:30:00Z",
                "lines":[{"variantId":"%s","quantity":2}]}
                """.formatted(variant);
        http.perform(put(path).contentType("application/json").content(body))
                .andExpect(status().isUnauthorized());
        http.perform(put(path).with(jwt()).contentType("application/json").content(body))
                .andExpect(status().isForbidden());
        var caller = jwt().jwt(token -> token.claim("azp", "order-service"))
                .authorities(new SimpleGrantedAuthority("SCOPE_product-service:reserve"));
        http.perform(put(path).with(caller).contentType("application/json").content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.result").value("APPLIED"))
                .andExpect(jsonPath("$.generation").value(0));
        http.perform(put(path).with(caller).contentType("application/json")
                .content(body.replace("\"generation\":0", "\"generation\":-1")))
                .andExpect(status().isBadRequest());
        assertEquals(8, quantity());
    }

    @Test
    void rejectsDeadlineChangesAndAbusiveDatesWithoutMovingStock() {
        assertThrows(fr.flowershop.productservice.exceptions.InvalidStockReservationRequestException.class,
                () -> service.reconcile(new StockReconciliationCommand(order, 0, Target.RESERVED,
                        DEADLINE.plusSeconds(1), lines())));
        assertEquals(10, quantity());
        reconcile(0, Target.RESERVED);
        assertEquals(Code.IDEMPOTENCY_CONFLICT, service.reconcile(new StockReconciliationCommand(
                order, 1, Target.CONFIRMED, DEADLINE.minusSeconds(1), lines())).code());
        assertEquals(8, quantity());
    }

    @Test
    void earlyReleaseAcceptsPastDeadlineAndBlocksAnyLateCreation() {
        when(stockReservationClock.instant()).thenReturn(DEADLINE.plusSeconds(1));
        assertEquals(Result.APPLIED, reconcile(1, Target.RELEASED).result());
        assertEquals(Code.STALE_GENERATION, reconcile(0, Target.RESERVED).code());
        assertEquals(10, quantity());
    }

    @Test
    void missingVariantReturnsDurableStockUnavailable() {
        var request = new StockReconciliationCommand(order, 0, Target.RESERVED, DEADLINE,
                List.of(new StockReservationLine(UUID.randomUUID(), 2)));
        assertEquals(Code.STOCK_UNAVAILABLE, service.reconcile(request).code());
        assertEquals(Result.REJECTED, service.reconcile(request).result());
        assertEquals(10, quantity());
    }

    @Test
    void identicalConcurrentRequestsDebitOnlyOnce() throws Exception {
        race(Target.RESERVED, 0, Target.RESERVED, 0);
        assertEquals(Result.APPLIED, reconcile(0, Target.RESERVED).result());
        assertEquals(8, quantity());
    }

    @Test
    void expiryWorkerRacesWithConfirmAndReleaseWithoutDoubleRestoration() throws Exception {
        reconcile(0, Target.RESERVED);
        when(stockReservationClock.instant()).thenReturn(DEADLINE);
        CyclicBarrier barrier = new CyclicBarrier(3);
        try (var executor = Executors.newFixedThreadPool(3)) {
            var expiry = executor.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                return service.expireBatch(100);
            });
            var confirm = executor.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                return reconcile(1, Target.CONFIRMED);
            });
            var release = executor.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                return reconcile(2, Target.RELEASED);
            });
            expiry.get(15, TimeUnit.SECONDS);
            confirm.get(15, TimeUnit.SECONDS);
            release.get(15, TimeUnit.SECONDS);
        }
        assertEquals(10, quantity());
        assertEquals(Result.APPLIED, reconcile(2, Target.RELEASED).result());
        assertEquals(10, quantity());
    }

    private List<StockReservationLine> lines() {
        return List.of(new StockReservationLine(variant, 2));
    }

    private StockReconciliationResult reconcile(long generation, Target target) {
        return service.reconcile(new StockReconciliationCommand(order, generation, target, DEADLINE, lines()));
    }

    private int quantity() {
        return jdbc.queryForObject("SELECT quantity FROM variant_stocks WHERE variant_id = ?",
                Integer.class, variant);
    }

    private void race(Target first, long firstGeneration, Target second, long secondGeneration) throws Exception {
        CyclicBarrier barrier = new CyclicBarrier(2);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var a = executor.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                return reconcile(firstGeneration, first);
            });
            var b = executor.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                return reconcile(secondGeneration, second);
            });
            a.get(15, TimeUnit.SECONDS);
            b.get(15, TimeUnit.SECONDS);
        }
    }
}
