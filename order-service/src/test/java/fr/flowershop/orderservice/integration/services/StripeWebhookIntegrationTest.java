package fr.flowershop.orderservice.integration.services;

import org.junit.jupiter.api.Tag;
import fr.flowershop.orderservice.models.*;
import fr.flowershop.orderservice.repositories.*;
import fr.flowershop.orderservice.support.PostgresTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@SpringBootTest(properties = {"flowershop.orders.webhook-enabled=true", "STRIPE_WEBHOOK_SECRET=whsec_fixture66"})
@AutoConfigureMockMvc
@Tag("integration")
class StripeWebhookIntegrationTest extends PostgresTestSupport {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired io.micrometer.core.instrument.MeterRegistry metrics;
    @Autowired OrderRepository orders;
    @Autowired PaymentRepository payments;
    @Autowired StockWorkflowRepository stocks;
    Order order;
    Payment payment;
    long second;

    @BeforeEach void setup() {
        db.execute("TRUNCATE orders, stripe_events CASCADE");
        Instant now = Instant.now();
        second = now.minusSeconds(5).getEpochSecond();
        order = orders.saveAndFlush(new Order("alice", UUID.randomUUID(), 1, "cart",
                new AddressSnapshot("Alice", "Rue Test", "34000", "Montpellier", "FR"),
                List.of(new OrderLineSnapshot(UUID.randomUUID(), UUID.randomUUID(), "SKU", "Rose", 2, 1000,
                        BigDecimal.ZERO, 0)), 500, now.minusSeconds(60), now.plusSeconds(1800)));
        var stock = new StockWorkflow(order.getId(), now);
        stock.done();
        stocks.saveAndFlush(stock);
        payment = new Payment(order, "attempt", now.minusSeconds(50));
        payment.attachStripeIntent("pi_fixture");
        payments.saveAndFlush(payment);
    }

    String event(String id, String type, String status, long timestamp) {
        return """
                {"id":"evt_%s","type":"payment_intent.%s","object":"event","created":%d,"livemode":false,
                "data":{"object":{"object":"payment_intent","id":"pi_fixture","status":"%s","livemode":false,
                "amount":2500,"currency":"eur","amount_received":2500,"metadata":{"orderId":"%s","paymentId":"%s"}}}}
                """.formatted(id, type, timestamp, status, order.getId(), payment.getId());
    }

    String success() { return event("success", "succeeded", "succeeded", second); }

    String signature(String body, long timestamp) throws Exception {
        var mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec("whsec_fixture66".getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] hash = mac.doFinal((timestamp + "." + body).getBytes(StandardCharsets.UTF_8));
        return "t=" + timestamp + ",v1=" + HexFormat.of().formatHex(hash);
    }

    int send(String body, String signature) throws Exception {
        var request = post("/webhooks/stripe").contentType("application/json").content(body);
        if (signature != null) { request.header("Stripe-Signature", signature); }
        return mvc.perform(request).andReturn().getResponse().getStatus();
    }

    int deliver(String body) throws Exception { return send(body, signature(body, Instant.now().getEpochSecond())); }
    PaymentStatus current() { return payments.findById(payment.getId()).orElseThrow().getStatus(); }
    int count(String table) { return db.queryForObject("SELECT count(*) FROM " + table, Integer.class); }

    @Test void authenticatesOriginalBytesBeforeProcessing() throws Exception {
        double rejectedBefore = metrics.counter("orders.webhook.rejected").count();
        String body = success();
        assertEquals(400, send(body, null));
        assertEquals(400, send(body, "t"));
        assertEquals(400, send(body, signature(body, second + 3600)));
        assertEquals(400, send(body, "t=" + second + ",v1=00"));
        assertEquals(400, send(body + " ", signature(body, second)));
        assertEquals(400, send(body, signature(body, second - 301)));
        assertEquals(400, deliver("{"));
        assertEquals(0, count("stripe_events"));
        assertEquals(7, metrics.counter("orders.webhook.rejected").count() - rejectedBefore);
    }

    @Test void concurrentSuccessIsDurableOnceAndStaleFailureCannotRegressIt() throws Exception {
        double paymentsBefore = metrics.counter("orders.payment.transitions", "status", "SUCCEEDED").count();
        String body = success();
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var a = pool.submit(() -> deliver(body));
            var b = pool.submit(() -> deliver(body));
            assertEquals(200, a.get(10, TimeUnit.SECONDS));
            assertEquals(200, b.get(10, TimeUnit.SECONDS));
        }
        assertEquals(1, count("stripe_events"));
        assertEquals(200, deliver(event("old", "payment_failed", "requires_payment_method", second - 1)));
        assertEquals(PaymentStatus.SUCCEEDED, current());
        assertEquals(1, count("outbox_events"));
        assertEquals(1, metrics.counter("orders.payment.transitions", "status", "SUCCEEDED").count() - paymentsBefore);
        assertEquals("CONFIRMING_STOCK", db.queryForObject("SELECT state FROM order_payment_resolutions", String.class));
    }

    @Test void retriesDeclineAndHandlesCancellation() throws Exception {
        assertEquals(200, deliver(event("declined","payment_failed","requires_payment_method",second - 2)));
        assertEquals(PaymentStatus.FAILED, current());
        assertEquals(200, deliver(event("retry","processing","processing",second)));
        assertEquals(200, deliver(event("stale","requires_action","requires_action",second - 1)));
        assertEquals(PaymentStatus.PROCESSING, current());
        assertEquals(200, deliver(event("cancel","canceled","canceled",second + 1)));
        assertEquals(PaymentStatus.CANCELLED, current());
    }

    @Test void unknownIntentCanBeRedeliveredAfterLocalAssociation() throws Exception {
        db.update("UPDATE payments SET stripe_intent_id=NULL");
        assertEquals(200, deliver(success()));
        assertEquals("UNKNOWN_INTENT", db.queryForObject("SELECT review_reason FROM stripe_events", String.class));
        db.update("UPDATE payments SET stripe_intent_id='pi_fixture'");
        assertEquals(200, deliver(success()));
        assertEquals(PaymentStatus.SUCCEEDED, current());
        assertEquals(1, count("stripe_events"));
    }

    @Test void mismatchesAreQuarantined() throws Exception {
        int id = 0;
        for (String body : List.of(success().replace("2500", "100"), success().replace("eur", "usd"),
                success().replace("false", "true"), success().replace(order.getId().toString(), "wrong-order"))) {
            assertEquals(200, deliver(body.replace("evt_success", "evt_bad" + ++id)));
        }
        assertEquals(4, db.queryForObject("SELECT count(*) FROM stripe_events WHERE review_reason='INTENT_MISMATCH'", Integer.class));
        assertEquals(PaymentStatus.CREATED, current());
    }

    @Test void expiredOrderRequiresCompensation() throws Exception {
        db.update("UPDATE orders SET expires_at=created_at + interval '10 seconds'");
        assertEquals(200, deliver(success()));
        assertEquals("COMPENSATION_REQUIRED", db.queryForObject("SELECT state FROM order_payment_resolutions", String.class));
    }

    @Test void failedOutboxWriteRollsBackBeforeAcknowledgement() throws Exception {
        db.execute("ALTER TABLE outbox_events ADD CONSTRAINT test_reject_success CHECK (event_type <> 'payment.succeeded')");
        try {
            assertEquals(503, deliver(success()));
            assertEquals(0, count("stripe_events"));
            assertEquals(0, count("order_payment_resolutions"));
            assertEquals(PaymentStatus.CREATED, current());
        } finally {
            db.execute("ALTER TABLE outbox_events DROP CONSTRAINT test_reject_success");
        }
        assertEquals(200, deliver(success()));
    }
}
