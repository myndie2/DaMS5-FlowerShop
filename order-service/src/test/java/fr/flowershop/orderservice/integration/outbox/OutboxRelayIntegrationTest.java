package fr.flowershop.orderservice.integration.outbox;

import fr.flowershop.orderservice.outbox.OutboxPublisher;
import fr.flowershop.orderservice.outbox.OutboxRelay;
import org.junit.jupiter.api.Tag;

import fr.flowershop.orderservice.models.*;
import fr.flowershop.orderservice.repositories.*;
import fr.flowershop.orderservice.support.PostgresTestSupport;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.ObjectMapper;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@SpringBootTest(properties = {"flowershop.orders.outbox.enabled=true", "flowershop.orders.outbox.topic=order-test",
        "flowershop.orders.outbox.poll-delay=3600000", "flowershop.orders.outbox.max-attempts=2",
        "spring.datasource.hikari.maximum-pool-size=2"})
@Tag("integration")
class OutboxRelayIntegrationTest extends PostgresTestSupport {
    @Autowired OutboxRelay relay;
    @Autowired OrderRepository orders;
    @Autowired PaymentRepository payments;
    @Autowired OutboxEventRepository events;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper mapper;
    @Autowired org.springframework.transaction.PlatformTransactionManager transactionManager;
    @MockitoBean OutboxPublisher publisher;
    Order order;

    @BeforeEach void setup() {
        db.execute("TRUNCATE orders CASCADE");
        Instant now = Instant.now();
        order = orders.saveAndFlush(new Order("alice", UUID.randomUUID(), 1, "cart",
                new AddressSnapshot("Alice", "Rue Test", "34000", "Montpellier", "FR"),
                List.of(new OrderLineSnapshot(UUID.randomUUID(), UUID.randomUUID(), "SKU", "Rose", 2, 1000,
                        BigDecimal.ZERO, 0)), 500, now, now.plusSeconds(1800)));
        Payment payment = new Payment(order, "attempt", now);
        payment.attachStripeIntent("pi_fixture");
        payment.applyVerifiedStatus(PaymentStatus.SUCCEEDED);
        payments.saveAndFlush(payment);
        order.confirmPayment(payment);
        orders.saveAndFlush(order);
    }

    private OutboxEvent enqueue(String type, Map<String,String> data) {
        return events.saveAndFlush(new OutboxEvent(order.getId(), type, data, Instant.now()));
    }

    @Test void publishesVersionedEnvelopeUsingOrderKey() throws Exception {
        OutboxEvent event = enqueue("order.paid", Map.of("orderId", order.getId().toString()));
        relay.poll();
        var body = ArgumentCaptor.forClass(String.class);
        verify(publisher).publish(eq("order-test"), eq(order.getId().toString()), body.capture(), any());
        var json = mapper.readTree(body.getValue());
        assertEquals(event.getId().toString(), json.path("eventId").asText());
        assertEquals(1, json.path("schemaVersion").asInt());
        assertEquals("order.paid", json.path("eventType").asText());
        assertNotNull(Instant.parse(json.path("occurredAt").asText()));
        assertNotNull(events.findById(event.getId()).orElseThrow().getPublishedAt());
        relay.poll();
        verifyNoMoreInteractions(publisher);
    }

    @Test void failureAndRetryPreservePaymentAndEventId() throws Exception {
        OutboxEvent event = enqueue("order.paid", Map.of("orderId", order.getId().toString()));
        doThrow(new IllegalStateException("unavailable")).doNothing().when(publisher).publish(any(), any(), any(), any());
        relay.poll();
        assertEquals(OrderStatus.PAID, orders.findById(order.getId()).orElseThrow().getStatus());
        assertNull(events.findById(event.getId()).orElseThrow().getPublishedAt());
        db.update("UPDATE outbox_events SET next_attempt_at=now()-interval '1 second' WHERE id=?", event.getId());
        relay.poll();
        var bodies = ArgumentCaptor.forClass(String.class);
        verify(publisher, times(2)).publish(eq("order-test"), eq(order.getId().toString()), bodies.capture(), any());
        assertEquals(bodies.getAllValues().get(0), bodies.getAllValues().get(1));
        assertNotNull(events.findById(event.getId()).orElseThrow().getPublishedAt());
    }

    @Test void blockedEventPreventsLaterEventsForSameOrder() throws Exception {
        OutboxEvent first = enqueue("order.paid", Map.of("orderId", order.getId().toString()));
        OutboxEvent second = enqueue("delivery.shipped", Map.of("status", "SHIPPED"));
        doThrow(new IllegalStateException("unavailable")).when(publisher).publish(any(), any(), any(), any());
        relay.poll();
        db.update("UPDATE outbox_events SET next_attempt_at=now()-interval '1 second' WHERE id=?", first.getId());
        relay.poll();
        assertNotNull(db.queryForObject("SELECT blocked_at FROM outbox_events WHERE id=?", java.sql.Timestamp.class, first.getId()));
        assertEquals(0, events.findById(second.getId()).orElseThrow().getAttempts());
        verify(publisher, times(2)).publish(any(), any(), any(), any());
    }

    @Test void expiredLeaseIsReclaimedAndSensitivePayloadNeverPublished() throws Exception {
        OutboxEvent event = enqueue("order.paid", Map.of("orderId", order.getId().toString()));
        db.update("UPDATE outbox_events SET lease_token=?,lease_until=now()+interval '1 minute',attempts=1 WHERE id=?", UUID.randomUUID(), event.getId());
        relay.poll();
        verifyNoInteractions(publisher);
        db.update("UPDATE outbox_events SET lease_until=now()-interval '1 second' WHERE id=?", event.getId());
        relay.poll();
        verify(publisher).publish(any(), any(), any(), any());
        OutboxEvent unsafe = enqueue("order.created", Map.of("address", "private"));
        relay.poll();
        assertEquals("INVALID_EVENT", db.queryForObject("SELECT last_error FROM outbox_events WHERE id=?", String.class, unsafe.getId()));
        verifyNoMoreInteractions(publisher);
    }
    @Test void crashAfterBrokerAckRedeliversSameEvent() throws Exception {
        OutboxEvent event = enqueue("order.paid", Map.of("orderId", order.getId().toString()));
        db.execute("ALTER TABLE outbox_events ADD CONSTRAINT test_hold_ack CHECK (published_at IS NULL)");
        try {
            relay.poll();
            assertNull(events.findById(event.getId()).orElseThrow().getPublishedAt());
        } finally {
            db.execute("ALTER TABLE outbox_events DROP CONSTRAINT test_hold_ack");
        }
        db.update("UPDATE outbox_events SET next_attempt_at=now()-interval '1 second' WHERE id=?", event.getId());
        relay.poll();
        var bodies = ArgumentCaptor.forClass(String.class);
        verify(publisher, times(2)).publish(eq("order-test"), eq(order.getId().toString()), bodies.capture(), any());
        assertEquals(bodies.getAllValues().get(0), bodies.getAllValues().get(1));
        assertNotNull(events.findById(event.getId()).orElseThrow().getPublishedAt());
    }

    @Test void rollbackBeforeCommitDoesNotPublish() {
        var transaction = new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        assertThrows(IllegalStateException.class, () -> transaction.executeWithoutResult(status -> {
            events.saveAndFlush(new OutboxEvent(order.getId(), "order.paid", Map.of("orderId", order.getId().toString()), Instant.now()));
            throw new IllegalStateException("rollback");
        }));
        relay.poll();
        assertEquals(0, events.count());
        verifyNoInteractions(publisher);
    }

    @Test void concurrentWorkersKeepOneOrderInSequence() throws Exception {
        OutboxEvent first = enqueue("order.paid", Map.of("orderId", order.getId().toString()));
        OutboxEvent second = enqueue("delivery.shipped", Map.of("status", "SHIPPED"));
        var sending = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        doAnswer(call -> {
            if (calls.getAndIncrement() == 0) {
                sending.countDown();
                if (!release.await(10, java.util.concurrent.TimeUnit.SECONDS)) { throw new IllegalStateException("timeout"); }
            }
            return null;
        }).when(publisher).publish(any(), any(), any(), any());
        try (var pool = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            var running = pool.submit(relay::poll);
            try {
                assertTrue(sending.await(10, java.util.concurrent.TimeUnit.SECONDS));
                relay.poll();
                assertEquals(1, calls.get());
            } finally {
                release.countDown();
            }
            running.get(10, java.util.concurrent.TimeUnit.SECONDS);
        }
        var bodies = ArgumentCaptor.forClass(String.class);
        verify(publisher, times(2)).publish(any(), any(), bodies.capture(), any());
        assertEquals(first.getId().toString(), mapper.readTree(bodies.getAllValues().get(0)).path("eventId").asText());
        assertEquals(second.getId().toString(), mapper.readTree(bodies.getAllValues().get(1)).path("eventId").asText());
    }

}
