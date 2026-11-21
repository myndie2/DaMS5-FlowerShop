package fr.flowershop.orderservice.integration.services;

import fr.flowershop.orderservice.services.RefundRequests;
import fr.flowershop.orderservice.services.CheckoutException;
import org.junit.jupiter.api.Tag;

import fr.flowershop.orderservice.models.*;
import fr.flowershop.orderservice.ports.RefundGateway;
import fr.flowershop.orderservice.repositories.*;
import fr.flowershop.orderservice.support.PostgresTestSupport;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"flowershop.orders.refunds-enabled=true", "flowershop.orders.webhook-enabled=true", "spring.datasource.hikari.maximum-pool-size=2"})
@AutoConfigureMockMvc
@Tag("integration")
class StripeRefundEventsIntegrationTest extends PostgresTestSupport {
    @org.springframework.test.context.DynamicPropertySource
    static void secret(org.springframework.test.context.DynamicPropertyRegistry properties) {
        properties.add("STRIPE_WEBHOOK_SECRET", () -> "whsec_" + "fixture66");
    }
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired OrderRepository orders;
    @Autowired PaymentRepository payments;
    @Autowired RefundRepository refunds;
    @Autowired RefundRequests requests;
    @MockitoBean RefundGateway gateway;
    @MockitoBean JwtDecoder decoder;
    Order order;
    Payment payment;
    long second;

    @BeforeEach void setup() {
        jdbc.execute("TRUNCATE orders, stripe_events CASCADE");
        Instant now = Instant.now();
        second = now.minusSeconds(5).getEpochSecond();
        order = orders.saveAndFlush(new Order("alice", UUID.randomUUID(), 1, "cart",
                new AddressSnapshot("Alice", "Rue Test", "34000", "Montpellier", "FR"),
                List.of(new OrderLineSnapshot(UUID.randomUUID(), UUID.randomUUID(), "SKU", "Rose", 2, 1000,
                        BigDecimal.ZERO, 0)), 500, now.minusSeconds(60), now.plusSeconds(1800)));
        payment = new Payment(order, "attempt", now.minusSeconds(50));
        payment.attachStripeIntent("pi_fixture");
        payment.applyVerifiedStatus(PaymentStatus.SUCCEEDED);
        payment = payments.saveAndFlush(payment);
    }

    String event(String id, String type, String state, long time, String metadata) {
        return """
                {"id":"evt_%s","type":"refund.%s","object":"event","created":%d,"livemode":false,
                 "data":{"object":{"object":"refund","id":"re_external","payment_intent":"pi_fixture",
                 "status":"%s","amount":1000,"currency":"eur","metadata":%s}}}
                """.formatted(id, type, time, state, metadata);
    }

    void deliver(String body) throws Exception {
        long timestamp = Instant.now().getEpochSecond();
        var mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec("whsec_fixture66".getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String signature = "t=" + timestamp + ",v1=" + HexFormat.of().formatHex(mac.doFinal((timestamp + "." + body).getBytes(StandardCharsets.UTF_8)));
        mvc.perform(post("/webhooks/stripe").contentType("application/json").header("Stripe-Signature", signature).content(body)).andExpect(status().isOk());
    }

    @Test void tracksDashboardRefundAndPreventsOverspending() throws Exception {
        String pending = event("external", "created", "pending", second, "{}");
        deliver(pending);
        deliver(pending);
        assertEquals(1, refunds.count());
        assertEquals(RefundStatus.PENDING, refunds.findAll().getFirst().getStatus());
        assertThrows(CheckoutException.class, () -> requests.create(order.getId(), payment.getId(), 1600, "Retour", "key", "alice"));
        deliver(event("success", "updated", "succeeded", second + 1, "{}"));
        deliver(event("older", "created", "pending", second, "{}"));
        assertEquals(RefundStatus.SUCCEEDED, refunds.findAll().getFirst().getStatus());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE event_type='refund.succeeded'", Integer.class));
    }

    @Test void rejectsWrongCurrencyForKnownPayment() throws Exception {
        deliver(event("bad", "created", "pending", second, "{}").replace("eur", "usd"));
        assertEquals(0, refunds.count());
        assertEquals("REFUND_MISMATCH", jdbc.queryForObject("SELECT review_reason FROM stripe_events", String.class));
    }
    @Test void failedEventAfterSuccessReleasesBalance() throws Exception {
        deliver(event("success", "created", "succeeded", second, "{}"));
        deliver(event("failure", "failed", "failed", second + 1, "{}"));
        assertEquals(RefundStatus.FAILED, refunds.findAll().getFirst().getStatus());
        assertEquals(2500, requests.create(order.getId(), payment.getId(), 2500, "Retour", "request", "alice").amountCents());
    }

}
