package fr.flowershop.orderservice.integration.services;

import fr.flowershop.orderservice.services.RefundRequests;
import fr.flowershop.orderservice.services.CheckoutException;
import org.junit.jupiter.api.Tag;

import fr.flowershop.orderservice.models.*;
import fr.flowershop.orderservice.repositories.*;
import fr.flowershop.orderservice.support.PostgresTestSupport;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = "spring.datasource.hikari.maximum-pool-size=2")
@Tag("integration")
class RefundRequestsIntegrationTest extends PostgresTestSupport {
    @Autowired RefundRequests requests;
    @Autowired OrderRepository orders;
    @Autowired PaymentRepository payments;
    @Autowired JdbcTemplate jdbc;
    Order order;
    Payment payment;

    @BeforeEach void setup() {
        jdbc.execute("TRUNCATE orders CASCADE");
        Instant now = Instant.now();
        order = orders.saveAndFlush(new Order("alice", UUID.randomUUID(), 1, "cart",
                new AddressSnapshot("Alice", "Rue Test", "34000", "Montpellier", "FR"),
                List.of(new OrderLineSnapshot(UUID.randomUUID(), UUID.randomUUID(), "SKU", "Rose", 2, 1000,
                        BigDecimal.ZERO, 0)), 500, now, now.plusSeconds(1800)));
        payment = new Payment(order, "attempt", now);
        payment.attachStripeIntent("pi_fixture");
        payment.applyVerifiedStatus(PaymentStatus.SUCCEEDED);
        payment = payments.saveAndFlush(payment);
    }

    @Test void requestIsIdempotentPrivateAndReviewIsAudited() {
        var first = requests.create(order.getId(), payment.getId(), 500, "Retour", "key", "alice");
        assertEquals(first, requests.create(order.getId(), payment.getId(), 500, "Retour", "key", "alice"));
        assertThrows(CheckoutException.class, () -> requests.create(order.getId(), payment.getId(), 600, "Retour", "key", "alice"));
        assertThrows(CheckoutException.class, () -> requests.list(order.getId(), "bob", false));
        var rejected = requests.decide(order.getId(), first.id(), false, "admin");
        assertEquals(RefundReviewStatus.REJECTED, rejected.reviewStatus());
        assertEquals(rejected, requests.decide(order.getId(), first.id(), false, "admin"));
        assertThrows(CheckoutException.class, () -> requests.decide(order.getId(), first.id(), true, "admin"));
        assertEquals(2500, requests.create(order.getId(), payment.getId(), 2500, "Retour", "another", "alice").amountCents());
    }

    @Test void concurrentRequestsCannotExceedPaidAmount() throws Exception {
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Callable<Boolean> first = () -> attempt("one");
            Callable<Boolean> second = () -> attempt("two");
            var a = pool.submit(first);
            var b = pool.submit(second);
            assertNotEquals(a.get(10, TimeUnit.SECONDS), b.get(10, TimeUnit.SECONDS));
        }
    }

    private boolean attempt(String key) {
        try {
            requests.create(order.getId(), payment.getId(), 2000, "Retour", key, "alice");
            return true;
        } catch (CheckoutException conflict) {
            return false;
        }
    }
}
