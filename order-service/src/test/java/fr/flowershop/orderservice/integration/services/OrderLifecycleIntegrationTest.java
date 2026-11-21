package fr.flowershop.orderservice.integration.services;

import org.junit.jupiter.api.Tag;
import fr.flowershop.orderservice.services.OrderLifecycleService;
import fr.flowershop.orderservice.services.OrderCreationService;
import fr.flowershop.orderservice.services.CheckoutException;
import fr.flowershop.orderservice.dto.CreateOrderRequest;
import fr.flowershop.orderservice.dto.OrderView;
import fr.flowershop.orderservice.models.*;
import fr.flowershop.orderservice.ports.CheckoutSources.*;
import fr.flowershop.orderservice.ports.StockReservationPort;
import fr.flowershop.orderservice.ports.StockReservationRejected;
import fr.flowershop.orderservice.ports.StockReservationPort.Result;
import fr.flowershop.orderservice.ports.StockReservationPort.Target;
import fr.flowershop.orderservice.repositories.*;
import fr.flowershop.orderservice.support.PostgresTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"flowershop.orders.creation-enabled=true", "flowershop.orders.shipping-cents=500",
        "flowershop.orders.stock.enabled=true", "flowershop.orders.stock.scheduler-enabled=false",
        "flowershop.orders.stock.max-attempts=2", "flowershop.orders.stock.retry-delay=1s",
        "flowershop.orders.stock.lease-duration=5s", "flowershop.orders.delivery-enabled=true",
        "spring.datasource.hikari.maximum-pool-size=2"})
@AutoConfigureMockMvc
@Tag("integration")
class OrderLifecycleIntegrationTest extends PostgresTestSupport {
    @Autowired private OrderCreationService creation;
    @Autowired private OrderLifecycleService lifecycle;
    @Autowired private OrderRepository orders;
    @Autowired private PaymentRepository payments;
    @Autowired private StockWorkflowRepository workflows;
    @Autowired private PaymentResolutionRepository resolutions;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private MockMvc mvc;
    @MockitoSpyBean private OutboxEventRepository outbox;
    @MockitoBean private CartSource carts;
    @MockitoBean private CatalogSource catalog;
    @MockitoBean private AddressSource addresses;
    @MockitoBean private PromotionSource promotions;
    @MockitoBean private JwtDecoder decoder;
    @MockitoBean private Clock clock;
    @MockitoBean private StockReservationPort stock;

    private static final Instant START = Instant.parse("2026-11-18T10:00:00Z");
    private final AtomicReference<Instant> time = new AtomicReference<>(START);
    private final UUID cartId = UUID.randomUUID();
    private final UUID addressId = UUID.randomUUID();
    private final UUID variantId = UUID.randomUUID();

    @BeforeEach
    void setup() {
        jdbc.execute("TRUNCATE orders, stripe_events CASCADE");
        when(clock.instant()).thenAnswer(call -> time.get());
        when(carts.load(any(), any())).thenAnswer(call -> new Cart(call.getArgument(0), 7,
                ((Caller) call.getArgument(1)).subject(), List.of(new CartLine(variantId, 1))));
        when(catalog.revalidate(any(), any())).thenReturn(new OrderLineSnapshot(UUID.randomUUID(), variantId,
                "ROSE", "Rose", 1, 1000, BigDecimal.valueOf(20), 0));
        when(addresses.loadOwned(any(), any())).thenReturn(
                new AddressSnapshot("Alice Test", "1 rue Test", "34000", "Montpellier", "FR"));
        when(stock.reconcile(any())).thenReturn(Result.APPLIED);
    }

    private OrderView create() {
        return creation.create(new CreateOrderRequest(cartId, 7L, addressId, null), "create",
                new Caller("alice", "test-only")).order();
    }

    private OrderView reserved() {
        OrderView order = create();
        lifecycle.reconcileOne(order.id());
        return creation.get(order.id(), "alice");
    }

    private Payment payment(OrderView order, boolean succeeded) {
        Payment payment = new Payment(orders.findById(order.id()).orElseThrow(), "payment", time.get());
        payment.attachStripeIntent("pi_" + UUID.randomUUID());
        if (succeeded) { payment.applyVerifiedStatus(PaymentStatus.SUCCEEDED); }
        return payments.saveAndFlush(payment);
    }

    private long events(String type) {
        return jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE event_type = ?", Long.class, type);
    }

    @Test
    void creationWaitsForReservationAndIsNotPayableUntilStockAcknowledged() {
        OrderView order = create();
        assertEquals(OrderStatus.PENDING_STOCK, order.status());
        assertThrows(IllegalStateException.class, () -> payment(order, false));
        assertEquals(order, creation.create(new CreateOrderRequest(cartId, 7L, addressId, null), "create",
                new Caller("alice", "test-only")).order());
        assertTrue(lifecycle.reconcileOne(order.id()));
        assertEquals(OrderStatus.PENDING_PAYMENT, creation.get(order.id(), "alice").status());
        assertFalse(lifecycle.reconcileOne(order.id()));
        verify(stock, times(1)).reconcile(any());
        assertEquals(1, events("order.stock_reserved"));
    }

    @Test
    void cancelIsOwnerOnlyVersionedIdempotentAndReleasesExactlyOnce() throws Exception {
        OrderView order = reserved();
        mvc.perform(post("/orders/" + order.id() + "/cancel").with(jwt().jwt(jwt -> jwt.subject("bob"))
                        .authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":" + order.version() + "}"))
                .andExpect(status().isNotFound());
        assertEquals("ORDER_CHANGED", assertThrows(CheckoutException.class,
                () -> lifecycle.cancel(order.id(), "alice", order.version() + 1)).getCode());
        OrderView cancelled = lifecycle.cancel(order.id(), "alice", order.version());
        assertEquals(OrderStatus.CANCELLED, cancelled.status());
        assertEquals(cancelled, lifecycle.cancel(order.id(), "alice", order.version()));
        lifecycle.reconcileOne(order.id());
        assertFalse(lifecycle.reconcileOne(order.id()));
        verify(stock, times(1)).reconcile(argThat(command -> command.target() == Target.RELEASED));
        assertEquals(1, events("order.cancelled"));
    }

    @Test
    void cancellationApiChecksJwtRoleAndExpectedVersion() throws Exception {
        OrderView order = create();
        String url = "/orders/" + order.id() + "/cancel";
        mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":0}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post(url).with(jwt()).contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":0}"))
                .andExpect(status().isForbidden());
        mvc.perform(post(url).with(jwt().jwt(jwt -> jwt.subject("alice"))
                        .authorities(new SimpleGrantedAuthority("ROLE_USER")))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post(url).with(jwt().jwt(jwt -> jwt.subject("alice"))
                        .authorities(new SimpleGrantedAuthority("ROLE_USER")))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":" + order.version() + "}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void expiresOnlyDueUnpaidOrdersAndQueuesDurableRelease() {
        OrderView order = reserved();
        assertEquals(0, lifecycle.expireDueOrders());
        time.set(START.plusSeconds(1800));
        assertEquals(1, lifecycle.expireDueOrders());
        assertEquals(0, lifecycle.expireDueOrders());
        assertEquals(OrderStatus.EXPIRED, creation.get(order.id(), "alice").status());
        assertEquals(Target.RELEASED, workflows.findById(order.id()).orElseThrow().getTarget());
        lifecycle.reconcileDueStock();
        assertEquals(StockWorkflow.Phase.DONE, workflows.findById(order.id()).orElseThrow().getPhase());
        assertEquals(1, events("order.expired"));
    }

    @Test
    void temporaryFailureRetriesSameOperationKeyAfterRestartWithoutDoubleReservation() {
        OrderView order = create();
        Set<String> remoteApplied = ConcurrentHashMap.newKeySet();
        AtomicInteger calls = new AtomicInteger();
        when(stock.reconcile(any())).thenAnswer(invocation -> {
            StockReservationPort.Command command = invocation.getArgument(0);
            remoteApplied.add(command.idempotencyKey());
            if (calls.incrementAndGet() == 1) { throw new IllegalStateException("lost-response"); }
            return Result.APPLIED;
        });
        lifecycle.reconcileOne(order.id());
        assertEquals(OrderStatus.PENDING_STOCK, creation.get(order.id(), "alice").status());
        assertFalse(lifecycle.reconcileOne(order.id()));
        time.set(START.plusSeconds(1));
        lifecycle.reconcileDueStock();
        assertEquals(1, remoteApplied.size());
        assertEquals(2, calls.get());
        assertEquals(OrderStatus.PENDING_PAYMENT, creation.get(order.id(), "alice").status());
    }

    @Test
    void expiredWorkerLeaseIsReclaimedFromDatabase() {
        OrderView order = create();
        jdbc.update("UPDATE order_stock_workflows SET phase='RUNNING', lease_token=?, lease_until=?, attempts=1 WHERE order_id=?",
                UUID.randomUUID(), java.sql.Timestamp.from(START.plusSeconds(5)), order.id());
        assertFalse(lifecycle.reconcileOne(order.id()));
        time.set(START.plusSeconds(6));
        assertTrue(lifecycle.reconcileOne(order.id()));
        assertEquals(OrderStatus.PENDING_PAYMENT, creation.get(order.id(), "alice").status());
        assertEquals(2, workflows.findById(order.id()).orElseThrow().getAttempts());
    }

    @Test
    void concurrentWorkersDoNotDispatchSameLiveLeaseTwice() throws Exception {
        OrderView order = create();
        CountDownLatch sent = new CountDownLatch(1);
        CountDownLatch finish = new CountDownLatch(1);
        when(stock.reconcile(any())).thenAnswer(call -> {
            sent.countDown();
            assertTrue(finish.await(10, TimeUnit.SECONDS));
            return Result.APPLIED;
        });
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<Boolean> first = executor.submit(() -> lifecycle.reconcileOne(order.id()));
            assertTrue(sent.await(10, TimeUnit.SECONDS));
            try {
                assertFalse(lifecycle.reconcileOne(order.id()));
            } finally { finish.countDown(); }
            assertTrue(first.get(10, TimeUnit.SECONDS));
        }
        verify(stock, times(1)).reconcile(any());
    }

    @Test
    void cancelDuringReservationFencesLateCompletionAndQueuesRelease() throws Exception {
        OrderView order = create();
        CountDownLatch sent = new CountDownLatch(1);
        CountDownLatch finish = new CountDownLatch(1);
        when(stock.reconcile(argThat(command -> command != null && command.target() == Target.RESERVED)))
                .thenAnswer(call -> {
                    sent.countDown();
                    assertTrue(finish.await(10, TimeUnit.SECONDS));
                    return Result.APPLIED;
                });
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<Boolean> worker = executor.submit(() -> lifecycle.reconcileOne(order.id()));
            assertTrue(sent.await(10, TimeUnit.SECONDS));
            try { lifecycle.cancel(order.id(), "alice", order.version()); }
            finally { finish.countDown(); }
            worker.get(10, TimeUnit.SECONDS);
        }
        assertEquals(OrderStatus.CANCELLED, creation.get(order.id(), "alice").status());
        StockWorkflow pending = workflows.findById(order.id()).orElseThrow();
        assertEquals(Target.RELEASED, pending.getTarget());
        assertEquals(1, pending.getGeneration());
        lifecycle.reconcileOne(order.id());
        verify(stock).reconcile(argThat(command -> command.target() == Target.RELEASED && command.generation() == 1));
        assertEquals(0, events("order.stock_reserved"));
    }

    @Test
    void simulatedAtomicProductReservationAllowsOnlyOneOrderForLastArticle() throws Exception {
        OrderView first = create();
        OrderView second = creation.create(new CreateOrderRequest(UUID.randomUUID(), 7L, addressId, null),
                "second", new Caller("bob", "test-only")).order();
        AtomicInteger available = new AtomicInteger(1);
        CyclicBarrier concurrent = new CyclicBarrier(2);
        when(stock.reconcile(any())).thenAnswer(call -> {
            StockReservationPort.Command command = call.getArgument(0);
            concurrent.await(10, TimeUnit.SECONDS);
            return command.target() != Target.RESERVED || available.compareAndSet(1, 0)
                    ? Result.APPLIED : Result.INSUFFICIENT_STOCK;
        });
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<Boolean> a = executor.submit(() -> lifecycle.reconcileOne(first.id()));
            Future<Boolean> b = executor.submit(() -> lifecycle.reconcileOne(second.id()));
            assertTrue(a.get(15, TimeUnit.SECONDS));
            assertTrue(b.get(15, TimeUnit.SECONDS));
        }
        assertEquals(Set.of(OrderStatus.PENDING_PAYMENT, OrderStatus.CANCELLED),
                Set.of(creation.get(first.id(), "alice").status(), creation.get(second.id(), "bob").status()));
        assertEquals(0, available.get());
    }

    @Test
    void expiredQueueNeverDispatchesNewReservation() {
        OrderView order = create();
        time.set(START.plusSeconds(1801));
        lifecycle.reconcileOne(order.id());
        assertEquals(OrderStatus.EXPIRED, creation.get(order.id(), "alice").status());
        verify(stock, never()).reconcile(argThat(command -> command != null && command.target() == Target.RESERVED));
        verify(stock).reconcile(argThat(command -> command.target() == Target.RELEASED));
    }

    @Test
    void eventFailureRollsBackCancellationAndReleaseRequestTogether() {
        OrderView order = reserved();
        doThrow(new org.springframework.dao.DataIntegrityViolationException("test-only"))
                .when(outbox).save(argThat(event -> event != null && "order.cancelled".equals(event.getEventType())));
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                () -> lifecycle.cancel(order.id(), "alice", order.version()));
        assertEquals(OrderStatus.PENDING_PAYMENT, creation.get(order.id(), "alice").status());
        assertEquals(Target.RESERVED, workflows.findById(order.id()).orElseThrow().getTarget());
        assertEquals(0, events("order.cancelled"));
    }

    @Test
    void successReceivedAfterCustomerCancellationIsTrackedForCompensation() {
        OrderView order = reserved();
        Payment payment = payment(order, false);
        lifecycle.cancel(order.id(), "alice", order.version());
        payment.applyVerifiedStatus(PaymentStatus.SUCCEEDED);
        payments.saveAndFlush(payment);
        lifecycle.recordVerifiedPayment(payment.getId(), START);
        assertEquals(OrderStatus.CANCELLED, creation.get(order.id(), "alice").status());
        assertEquals(PaymentResolution.State.COMPENSATION_REQUIRED,
                resolutions.findById(payment.getId()).orElseThrow().getState());
        assertEquals(1, events("payment.compensation_required"));
    }

    @Test
    void latePaymentAfterExpirationRemainsVisibleAndDoesNotResurrectOrder() {
        OrderView order = reserved();
        Payment payment = payment(order, false);
        time.set(START.plusSeconds(1801));
        lifecycle.expireOne(order.id());
        payment.applyVerifiedStatus(PaymentStatus.SUCCEEDED);
        payments.saveAndFlush(payment);
        lifecycle.recordVerifiedPayment(payment.getId(), START.plusSeconds(1801));
        lifecycle.recordVerifiedPayment(payment.getId(), START.plusSeconds(1801));
        assertEquals(OrderStatus.EXPIRED, creation.get(order.id(), "alice").status());
        assertEquals(PaymentResolution.State.COMPENSATION_REQUIRED,
                resolutions.findById(payment.getId()).orElseThrow().getState());
        assertEquals(1, events("payment.compensation_required"));
        assertEquals(Target.RELEASED, workflows.findById(order.id()).orElseThrow().getTarget());
    }

    @Test
    void timelyVerifiedPaymentProtectsConfirmationFromExpirationAndCancellation() {
        OrderView order = reserved();
        Payment payment = payment(order, true);
        lifecycle.recordVerifiedPayment(payment.getId(), START);
        assertEquals("ORDER_NOT_CANCELLABLE", assertThrows(CheckoutException.class,
                () -> lifecycle.cancel(order.id(), "alice", order.version())).getCode());
        time.set(START.plusSeconds(1801));
        assertFalse(lifecycle.expireOne(order.id()));
        assertEquals(0, lifecycle.expireDueOrders());
        lifecycle.reconcileOne(order.id());
        assertEquals(OrderStatus.PAID, creation.get(order.id(), "alice").status());
        lifecycle.recordVerifiedPayment(payment.getId(), START);
        assertEquals(1, events("order.paid"));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM deliveries WHERE order_id=?", Integer.class, order.id()));
        assertEquals(0, events("payment.compensation_required"));
        assertThrows(CheckoutException.class, () -> lifecycle.cancel(order.id(), "alice", order.version()));
    }

    @Test
    void failedConfirmationRequiresCompensationAndReleaseWithoutMarkingPaid() {
        OrderView order = reserved();
        Payment payment = payment(order, true);
        lifecycle.recordVerifiedPayment(payment.getId(), START);
        when(stock.reconcile(argThat(command -> command != null && command.target() == Target.CONFIRMED)))
                .thenReturn(Result.INSUFFICIENT_STOCK);
        lifecycle.reconcileOne(order.id());
        assertEquals(OrderStatus.CANCELLED, creation.get(order.id(), "alice").status());
        assertEquals(PaymentResolution.State.COMPENSATION_REQUIRED,
                resolutions.findById(payment.getId()).orElseThrow().getState());
        assertEquals(Target.RELEASED, workflows.findById(order.id()).orElseThrow().getTarget());
        assertEquals(0, events("order.paid"));
        assertEquals(1, events("payment.compensation_required"));
    }

    @Test
    void rejectedConfirmationKeepsReasonAndRequiresCompensation() {
        OrderView order = reserved();
        Payment payment = payment(order, true);
        lifecycle.recordVerifiedPayment(payment.getId(), START);
        when(stock.reconcile(argThat(command -> command != null && command.target() == Target.CONFIRMED)))
                .thenThrow(new StockReservationRejected("RESERVATION_EXPIRED"));
        lifecycle.reconcileOne(order.id());
        assertEquals(PaymentResolution.State.COMPENSATION_REQUIRED,
                resolutions.findById(payment.getId()).orElseThrow().getState());
        assertEquals(0, events("order.paid"));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM outbox_events "
                + "WHERE order_id=? AND event_type='order.stock_review_required' "
                + "AND payload->>'reason'='RESERVATION_EXPIRED'", Integer.class, order.id()));
    }

    @Test
    void releaseRetryExhaustionIsPersistedForReviewNotReportedAsSuccess() {
        OrderView order = reserved();
        lifecycle.cancel(order.id(), "alice", order.version());
        when(stock.reconcile(argThat(command -> command != null && command.target() == Target.RELEASED)))
                .thenThrow(new IllegalStateException("test-only-unavailable"));
        lifecycle.reconcileOne(order.id());
        time.set(START.plusSeconds(1));
        lifecycle.reconcileOne(order.id());
        StockWorkflow row = workflows.findById(order.id()).orElseThrow();
        assertEquals(StockWorkflow.Phase.REVIEW_REQUIRED, row.getPhase());
        assertEquals("STOCK_UNAVAILABLE", row.getLastErrorCode());
        assertFalse(lifecycle.reconcileOne(order.id()));
        assertEquals(1, events("order.stock_review_required"));
    }

    @Test
    void unpaidOrUnknownPaymentCannotConfirmStockOrPayOrder() {
        OrderView order = reserved();
        Payment payment = payment(order, false);
        assertThrows(CheckoutException.class, () -> lifecycle.recordVerifiedPayment(payment.getId(), START));
        assertThrows(CheckoutException.class, () -> lifecycle.recordVerifiedPayment(UUID.randomUUID(), START));
        assertEquals(OrderStatus.PENDING_PAYMENT, creation.get(order.id(), "alice").status());
        assertEquals(0, resolutions.count());
    }
}
