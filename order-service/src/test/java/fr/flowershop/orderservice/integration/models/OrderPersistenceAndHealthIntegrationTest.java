package fr.flowershop.orderservice.integration.models;

import org.junit.jupiter.api.Tag;
import fr.flowershop.orderservice.support.OrderFixtures;
import fr.flowershop.orderservice.models.StripeEvent;
import fr.flowershop.orderservice.models.Refund;
import fr.flowershop.orderservice.models.PaymentStatus;
import fr.flowershop.orderservice.models.Payment;
import fr.flowershop.orderservice.models.OutboxEvent;
import fr.flowershop.orderservice.models.OrderStatus;
import fr.flowershop.orderservice.models.Order;
import fr.flowershop.orderservice.models.DeliveryStatus;
import fr.flowershop.orderservice.models.Delivery;
import fr.flowershop.orderservice.repositories.*;
import fr.flowershop.orderservice.support.PostgresTestSupport;
import jakarta.persistence.EntityManager;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Tag("integration")
class OrderPersistenceAndHealthIntegrationTest extends PostgresTestSupport {
    @Autowired private OrderRepository orders;
    @Autowired private PaymentRepository payments;
    @Autowired private RefundRepository refunds;
    @Autowired private DeliveryRepository deliveries;
    @Autowired private StripeEventRepository stripeEvents;
    @Autowired private OutboxEventRepository outbox;
    @Autowired private EntityManager entityManager;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private Flyway flyway;
    @Autowired private DataSource dataSource;
    @Autowired private PlatformTransactionManager transactionManager;
    @Value("${local.server.port}") private int port;
    @Value("${local.management.port}") private int managementPort;

    @Test
    @Transactional
    void roundTripsEntireModelAndJsonOutboxWithHibernateSchemaValidation() {
        Order order = orders.saveAndFlush(OrderFixtures.order());
        Payment payment = payments.saveAndFlush(OrderFixtures.paidPayment(order));
        order.confirmPayment(payment);
        orders.flush();
        Refund refund = refunds.saveAndFlush(new Refund(payment, "partial", 100, "Retour", "admin-test", Instant.now()));
        Delivery delivery = deliveries.saveAndFlush(new Delivery(order, Instant.now()));
        StripeEvent event = stripeEvents.saveAndFlush(new StripeEvent("evt_" + UUID.randomUUID(),
                "payment_intent.succeeded", payment.getStripeIntentId(), Instant.now()));
        OutboxEvent message = outbox.saveAndFlush(new OutboxEvent(order.getId(), "order.paid",
                Map.of("orderId", order.getId().toString()), Instant.now()));
        entityManager.clear();

        Order loaded = orders.findById(order.getId()).orElseThrow();
        assertEquals(OrderStatus.PAID, loaded.getStatus());
        assertEquals(1, loaded.getItems().size());
        assertEquals(3498, loaded.getItems().getFirst().getTotalCents());
        assertEquals("Montpellier", loaded.getAddress().getCity());
        assertEquals(PaymentStatus.SUCCEEDED, payments.findById(payment.getId()).orElseThrow().getStatus());
        assertEquals(100, refunds.findById(refund.getId()).orElseThrow().getAmountCents());
        assertEquals(DeliveryStatus.TO_PREPARE, deliveries.findById(delivery.getId()).orElseThrow().getStatus());
        assertEquals(event.getEventType(), stripeEvents.findById(event.getEventId()).orElseThrow().getEventType());
        assertEquals(message.getPayload(), outbox.findById(message.getId()).orElseThrow().getPayload());
    }

    @Test
    void secondFlywayRunPreservesExistingOrdersAndDoesNotReapplyMigration() {
        Order order = orders.saveAndFlush(OrderFixtures.order());
        assertEquals(0, flyway.migrate().migrationsExecuted);
        assertTrue(orders.existsById(order.getId()));
        assertEquals(9, jdbc.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE success", Integer.class));
    }

    @Test
    void migrationAddsStoreAddressToExistingPickupOrders() {
        String schema = "pickup_" + UUID.randomUUID().toString().replace("-", "");
        Flyway v7 = Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema)
                .locations("classpath:db/migration").target("7").cleanDisabled(false).load();
        Flyway latest = Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema)
                .locations("classpath:db/migration").cleanDisabled(false).load();
        try {
            v7.migrate();
            UUID orderId = UUID.randomUUID();
            jdbc.update("INSERT INTO " + schema + ".orders "
                    + "(id,customer_subject,cart_id,cart_version,idempotency_key,currency,items_total_cents,shipping_cents,"
                    + "total_cents,status,created_at,expires_at,version,delivery_mode) "
                    + "VALUES (?,?,?,0,?,'eur',100,0,100,'PENDING_PAYMENT',now(),now()+interval '1 hour',0,'STORE_PICKUP')",
                    orderId, "alice", UUID.randomUUID(), "pickup-migration");
            assertEquals(2, latest.migrate().migrationsExecuted);
            assertEquals("Polytech Montpellier", jdbc.queryForObject(
                    "SELECT recipient FROM " + schema + ".orders WHERE id=?", String.class, orderId));
            assertEquals("34095", jdbc.queryForObject(
                    "SELECT postal_code FROM " + schema + ".orders WHERE id=?", String.class, orderId));
        } finally {
            latest.clean();
        }
    }

    @Test
    void outboxMigrationPreservesEarlierEventsAndAssignsStableSequence() {
        String schema = "outbox_" + UUID.randomUUID().toString().replace("-", "");
        Flyway v8 = Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema)
                .locations("classpath:db/migration").target("8").cleanDisabled(false).load();
        Flyway latest = Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema)
                .locations("classpath:db/migration").cleanDisabled(false).load();
        try {
            v8.migrate();
            UUID orderId = UUID.randomUUID();
            jdbc.update("INSERT INTO " + schema + ".orders "
                    + "(id,customer_subject,cart_id,cart_version,idempotency_key,currency,items_total_cents,shipping_cents,"
                    + "total_cents,recipient,address_line,postal_code,city,country_code,status,created_at,expires_at,version) "
                    + "VALUES (?,?,?,0,?,'eur',100,0,100,'Alice','Rue','34000','Montpellier','FR',"
                    + "'PENDING_PAYMENT',now(),now()+interval '1 hour',0)", orderId, "alice", UUID.randomUUID(), "outbox-migration");
            UUID late = UUID.randomUUID();
            UUID early = UUID.randomUUID();
            jdbc.update("INSERT INTO " + schema + ".outbox_events "
                    + "(id,order_id,event_type,schema_version,payload,occurred_at,attempts,version) "
                    + "VALUES (?,?,'order.paid',1,'{}'::jsonb,now(),0,0), (?,?,'order.created',1,'{}'::jsonb,now()-interval '1 second',0,0)",
                    late, orderId, early, orderId);
            assertEquals(1, latest.migrate().migrationsExecuted);
            Long earlier = jdbc.queryForObject("SELECT outbox_sequence FROM " + schema + ".outbox_events WHERE id=?", Long.class, early);
            Long later = jdbc.queryForObject("SELECT outbox_sequence FROM " + schema + ".outbox_events WHERE id=?", Long.class, late);
            assertNotNull(earlier);
            assertNotNull(later);
            assertTrue(earlier < later);
            UUID next = UUID.randomUUID();
            jdbc.update("INSERT INTO " + schema + ".outbox_events "
                    + "(id,order_id,event_type,schema_version,payload,occurred_at,attempts,version) "
                    + "VALUES (?,?,'delivery.shipped',1,'{}'::jsonb,now(),0,0)", next, orderId);
            assertTrue(jdbc.queryForObject("SELECT outbox_sequence FROM " + schema + ".outbox_events WHERE id=?", Long.class, next) > later);
        } finally {
            latest.clean();
        }
    }

    @Test
    void databaseRejectsDuplicateRequestsButScopesKeysToCustomer() {
        Order first = orders.saveAndFlush(OrderFixtures.order());
        Order duplicate = new Order(first.getCustomerSubject(), UUID.randomUUID(), 0, first.getIdempotencyKey(),
                first.getAddress(), java.util.List.of(OrderFixtures.line(1, 100, 0)), 0,
                first.getCreatedAt(), first.getExpiresAt());
        assertThrows(DataIntegrityViolationException.class, () -> orders.saveAndFlush(duplicate));
        Order otherCustomer = new Order("another-client", first.getCartId(), 0, first.getIdempotencyKey(),
                first.getAddress(), java.util.List.of(OrderFixtures.line(1, 100, 0)), 0,
                first.getCreatedAt(), first.getExpiresAt());
        assertNotNull(orders.saveAndFlush(otherCustomer).getId());
    }

    @Test
    void optimisticLockPreventsConcurrentCancellationAndPaymentConfirmation() {
        Order original = orders.saveAndFlush(OrderFixtures.order());
        Order stale = orders.findById(original.getId()).orElseThrow();
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.executeWithoutResult(status -> orders.findById(original.getId()).orElseThrow().cancel());
        stale.confirmPayment(OrderFixtures.paidPayment(stale));
        assertThrows(OptimisticLockingFailureException.class, () -> orders.saveAndFlush(stale));
        assertEquals(OrderStatus.CANCELLED, orders.findById(original.getId()).orElseThrow().getStatus());
    }

    @Test
    void databaseRejectsInvalidStatusAmountsAndLossOfHistory() {
        Order order = orders.saveAndFlush(OrderFixtures.order());
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("UPDATE orders SET status = 'SHIPPED' WHERE id = ?", order.getId()));
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("UPDATE orders SET total_cents = 1 WHERE id = ?", order.getId()));
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("UPDATE order_items SET quantity = 0 WHERE order_id = ?", order.getId()));
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("DELETE FROM orders WHERE id = ?", order.getId()));
    }

    @Test
    void databaseEnforcesPaymentAmountAndOneCurrentIntent() {
        Order order = orders.saveAndFlush(OrderFixtures.order());
        Payment first = payments.saveAndFlush(new Payment(order, "first", Instant.now()));
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("UPDATE payments SET amount_cents = 1 WHERE id = ?", first.getId()));
        assertThrows(DataIntegrityViolationException.class,
                () -> payments.saveAndFlush(new Payment(order, "second", Instant.now())));
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("UPDATE payments SET status = 'SUCCEEDED' WHERE id = ?", first.getId()));
    }

    @Test
    void databaseRejectsReusingStripeIntentAcrossOrders() {
        Order first = orders.saveAndFlush(OrderFixtures.order());
        Order second = orders.saveAndFlush(OrderFixtures.order());
        String intentId = "pi_" + UUID.randomUUID();
        Payment firstPayment = new Payment(first, "first", Instant.now());
        firstPayment.attachStripeIntent(intentId);
        payments.saveAndFlush(firstPayment);
        Payment secondPayment = new Payment(second, "second", Instant.now());
        secondPayment.attachStripeIntent(intentId);
        assertThrows(DataIntegrityViolationException.class, () -> payments.saveAndFlush(secondPayment));
    }

    @Test
    void databasePreventsRefundFromReferencingAnotherOrdersPayment() {
        Order first = orders.saveAndFlush(OrderFixtures.order());
        Order second = orders.saveAndFlush(OrderFixtures.order());
        Payment payment = payments.saveAndFlush(OrderFixtures.paidPayment(first));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("""
                INSERT INTO refunds (id, order_id, payment_id, request_key, amount_cents,
                    reason, requested_by, status, created_at)
                VALUES (?, ?, ?, 'test', 100, 'test', 'admin', 'PENDING', now())
                """, UUID.randomUUID(), second.getId(), payment.getId()));
    }

    @Test
    void databaseDeduplicatesStripeEventsAndRejectsInvalidOutboxPayloads() {
        String eventId = "evt_" + UUID.randomUUID();
        jdbc.update("""
                INSERT INTO stripe_events (event_id, event_type, stripe_object_id, received_at)
                VALUES (?, 'payment_intent.succeeded', 'pi_test', now())
                """, eventId);
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("""
                INSERT INTO stripe_events (event_id, event_type, stripe_object_id, received_at)
                VALUES (?, 'payment_intent.succeeded', 'pi_test', now())
                """, eventId));
        Order order = orders.saveAndFlush(OrderFixtures.order());
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("""
                INSERT INTO outbox_events (id, order_id, event_type, schema_version, payload, occurred_at)
                VALUES (?, ?, 'order.paid', 1, '[]'::jsonb, now())
                """, UUID.randomUUID(), order.getId()));
    }

    @Test
    void healthAndProbesArePublicWithoutLeakingDatabaseOrOpeningBusinessApis() throws Exception {
        try (HttpClient client = HttpClient.newHttpClient()) {
            HttpResponse<String> health = get(client, managementPort, "/actuator/health");
            assertEquals(200, health.statusCode());
            assertTrue(health.body().contains("UP"));
            assertFalse(health.body().contains("components"));
            assertFalse(health.body().contains("jdbc"));
            assertEquals(200, get(client, port, "/livez").statusCode());
            assertEquals(200, get(client, port, "/readyz").statusCode());
            assertEquals(403, get(client, port, "/orders").statusCode());
            assertEquals(403, get(client, port, "/actuator/prometheus").statusCode());
        }
    }

    private HttpResponse<String> get(HttpClient client, int serverPort, String path) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + serverPort + path))
                .GET().build(), HttpResponse.BodyHandlers.ofString());
    }
}
