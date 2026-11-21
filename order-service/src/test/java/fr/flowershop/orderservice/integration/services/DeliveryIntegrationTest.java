package fr.flowershop.orderservice.integration.services;

import fr.flowershop.orderservice.services.DeliveryService;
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
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"flowershop.orders.delivery-enabled=true", "spring.datasource.hikari.maximum-pool-size=2"})
@AutoConfigureMockMvc
@Tag("integration")
class DeliveryIntegrationTest extends PostgresTestSupport {
    @Autowired DeliveryService delivery;
    @Autowired OrderRepository orders;
    @Autowired PaymentRepository payments;
    @Autowired RefundRepository refunds;
    @Autowired JdbcTemplate db;
    @Autowired MockMvc mvc;
    @MockitoBean JwtDecoder decoder;
    Order order;
    Payment payment;

    @BeforeEach void setup() {
        db.execute("TRUNCATE orders CASCADE");
        Instant now = Instant.now();
        order = orders.saveAndFlush(new Order("alice", UUID.randomUUID(), 1, "cart",
                new AddressSnapshot("Alice", "Rue Test", "34000", "Montpellier", "FR"),
                List.of(new OrderLineSnapshot(UUID.randomUUID(), UUID.randomUUID(), "SKU", "Rose", 2, 1000,
                        BigDecimal.ZERO, 0)), 500, now, now.plusSeconds(1800)));
        payment = new Payment(order, "attempt", now);
        payment.attachStripeIntent("pi_fixture");
        payment.applyVerifiedStatus(PaymentStatus.SUCCEEDED);
        payment = payments.saveAndFlush(payment);
        order.confirmPayment(payment);
        order = orders.saveAndFlush(order);
    }

    @Test void manualLifecyclePersistsHistoryAndRejectsOldVersion() {
        var initial = delivery.ensure(order.getId(), "admin");
        assertEquals(DeliveryStatus.TO_PREPARE, initial.status());
        assertEquals("Rue Test", initial.address().addressLine());
        var preparing = delivery.transition(order.getId(), DeliveryStatus.PREPARING, initial.version(), null, null, "admin");
        assertThrows(CheckoutException.class, () -> delivery.transition(order.getId(), DeliveryStatus.SHIPPED, initial.version(), "Poste", "AB", "admin"));
        assertThrows(CheckoutException.class, () -> delivery.transition(order.getId(), DeliveryStatus.DELIVERED, preparing.version(), null, null, "admin"));
        var shipped = delivery.transition(order.getId(), DeliveryStatus.SHIPPED, preparing.version(), "Poste", "AB", "admin");
        var delivered = delivery.transition(order.getId(), DeliveryStatus.DELIVERED, shipped.version(), null, null, "admin");
        assertEquals("AB", delivered.trackingNumber());
        assertEquals(4, delivery.history(order.getId(), "alice", false).size());
        assertEquals(4, db.queryForObject("SELECT count(*) FROM outbox_events WHERE event_type LIKE 'delivery.%'", Integer.class));
    }

    @Test void cannotSendFullyRefundedOrder() {
        var first = delivery.ensure(order.getId(), "admin");
        var preparing = delivery.transition(order.getId(), DeliveryStatus.PREPARING, first.version(), null, null, "admin");
        Refund refund = new Refund(payment, "request", 2500, "Retour", "alice", Instant.now());
        refund.review(RefundReviewStatus.APPROVED, "admin", Instant.now());
        refund.attachStripeRefund("re_fixture");
        refund.applyVerifiedStatus(RefundStatus.SUCCEEDED);
        refunds.saveAndFlush(refund);
        assertThrows(CheckoutException.class, () -> delivery.transition(order.getId(), DeliveryStatus.SHIPPED, preparing.version(), "Poste", "AB", "admin"));
    }

    @Test void concurrentUpdatesAcceptOneVersion() throws Exception {
        var first = delivery.ensure(order.getId(), "admin");
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Callable<Boolean> transition = () -> {
                try { delivery.transition(order.getId(), DeliveryStatus.PREPARING, first.version(), null, null, "admin"); return true; }
                catch (CheckoutException failure) { return false; }
            };
            var a = pool.submit(transition);
            var b = pool.submit(transition);
            assertNotEquals(a.get(10, TimeUnit.SECONDS), b.get(10, TimeUnit.SECONDS));
        }
    }

    @Test void endpointsRestrictOwnerAndAdmin() throws Exception {
        delivery.ensure(order.getId(), "admin");
        var alice = jwt().jwt(token -> token.subject("alice")).authorities(new SimpleGrantedAuthority("ROLE_USER"));
        var bob = jwt().jwt(token -> token.subject("bob")).authorities(new SimpleGrantedAuthority("ROLE_USER"));
        var admin = jwt().jwt(token -> token.subject("staff")).authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
        String path = "/orders/" + order.getId() + "/delivery";
        String adminPath = "/admin/orders/" + order.getId() + "/delivery";
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        mvc.perform(get(path).with(bob)).andExpect(status().isNotFound());
        mvc.perform(get(path).with(alice)).andExpect(status().isOk()).andExpect(jsonPath("$.address.addressLine").value("Rue Test"));
        String body = "{\"status\":\"PREPARING\",\"expectedVersion\":0}";
        mvc.perform(patch(adminPath).with(alice).contentType("application/json").content(body)).andExpect(status().isForbidden());
        mvc.perform(patch(adminPath).with(admin).contentType("application/json").content(body)).andExpect(status().isOk());
    }
    @Test void unpaidOrderCannotHaveDelivery() {
        Instant now = Instant.now();
        Order unpaid = orders.saveAndFlush(new Order("bob", UUID.randomUUID(), 1, "unpaid",
                new AddressSnapshot("Bob", "Rue Test", "34000", "Montpellier", "FR"),
                List.of(new OrderLineSnapshot(UUID.randomUUID(), UUID.randomUUID(), "SKU2", "Rose", 1, 1000,
                        BigDecimal.ZERO, 0)), 0, now, now.plusSeconds(1800)));
        assertThrows(CheckoutException.class, () -> delivery.ensure(unpaid.getId(), "admin"));
    }

    @Test void trackingCanBeAddedAfterShipmentAndReturnDoesNotRefund() {
        var first = delivery.ensure(order.getId(), "admin");
        var preparing = delivery.transition(order.getId(), DeliveryStatus.PREPARING, first.version(), null, null, "admin");
        var shipped = delivery.transition(order.getId(), DeliveryStatus.SHIPPED, preparing.version(), null, null, "admin");
        var tracked = delivery.transition(order.getId(), DeliveryStatus.SHIPPED, shipped.version(), "Poste", "REF", "admin");
        assertEquals("REF", tracked.trackingNumber());
        var returned = delivery.transition(order.getId(), DeliveryStatus.RETURNED, tracked.version(), null, null, "admin");
        assertEquals(DeliveryStatus.RETURNED, returned.status());
        assertEquals(0, refunds.count());
    }

}
