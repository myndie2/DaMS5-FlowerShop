package fr.flowershop.orderservice.integration.services;

import org.junit.jupiter.api.Tag;
import fr.flowershop.orderservice.services.PaymentPreparation;
import fr.flowershop.orderservice.services.CheckoutException;
import fr.flowershop.orderservice.models.*;
import fr.flowershop.orderservice.ports.PaymentIntentPort;
import fr.flowershop.orderservice.repositories.*;
import fr.flowershop.orderservice.support.PostgresTestSupport;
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
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "flowershop.orders.payments-enabled=true")
@AutoConfigureMockMvc
@Tag("integration")
class PaymentPreparationIntegrationTest extends PostgresTestSupport {
    @Autowired private OrderRepository orders;
    @Autowired private StockWorkflowRepository stocks;
    @Autowired private PaymentRepository payments;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PaymentPreparation service;
    @Autowired private MockMvc mvc;
    @MockitoBean private JwtDecoder decoder;
    @MockitoBean private PaymentIntentPort stripe;
    private Order order;
    private static final PaymentIntentPort.Intent READY = new PaymentIntentPort.Intent("pi_test", "requires_payment_method", "test_secret");

    @BeforeEach void setup() {
        jdbc.execute("TRUNCATE orders CASCADE");
        Instant now = Instant.now();
        order = orders.saveAndFlush(new Order("alice", UUID.randomUUID(), 1, "cart",
                new AddressSnapshot("Alice", "Rue Test", "34000", "Montpellier", "FR"),
                List.of(new OrderLineSnapshot(UUID.randomUUID(), UUID.randomUUID(), "SKU", "Rose", 2, 1000,
                        BigDecimal.ZERO, 0)), 500, now, now.plusSeconds(1800)));
        when(stripe.prepare(any())).thenReturn(READY);
    }

    private void reserve() {
        StockWorkflow stock = new StockWorkflow(order.getId(), Instant.now());
        stock.done();
        stocks.saveAndFlush(stock);
    }

    private PaymentPreparation.Response prepare(String key) { return service.prepare(order.getId(), "alice", key); }

    @Test void rejectsUnreservedExpiredAndOtherOwner() {
        assertThrows(CheckoutException.class, () -> prepare("one"));
        reserve();
        assertEquals(404, assertThrows(CheckoutException.class, () -> service.prepare(order.getId(), "bob", "one")).getStatus().value());
        jdbc.update("UPDATE orders SET created_at=now()-interval '1 hour', expires_at=now()-interval '1 second' WHERE id=?", order.getId());
        assertThrows(CheckoutException.class, () -> prepare("one"));
        verifyNoInteractions(stripe);
    }

    @Test void lostResponseAndConcurrentRetriesReuseDurableAttempt() throws Exception {
        reserve();
        Set<UUID> remoteIds = ConcurrentHashMap.newKeySet();
        when(stripe.prepare(any())).thenAnswer(call -> {
            PaymentIntentPort.Attempt attempt = call.getArgument(0);
            assertEquals(2500, attempt.amount());
            assertEquals("eur", attempt.currency());
            if (remoteIds.add(attempt.paymentId())) { throw CheckoutException.unavailable(); }
            return READY;
        });
        assertThrows(CheckoutException.class, () -> prepare("one"));
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var a = pool.submit(() -> prepare("one"));
            var b = pool.submit(() -> prepare("one"));
            assertEquals(a.get(10, TimeUnit.SECONDS), b.get(10, TimeUnit.SECONDS));
        }
        assertEquals(1, remoteIds.size());
        assertEquals(1, payments.count());
        assertThrows(CheckoutException.class, () -> prepare("different-key"));
        assertEquals("pi_test", payments.findAll().getFirst().getStripeIntentId());
    }

    @Test void confirmedRemoteCancellationRequiresFreshKey() {
        reserve();
        prepare("first");
        when(stripe.prepare(any())).thenReturn(new PaymentIntentPort.Intent("pi_test", "canceled", null));
        assertThrows(CheckoutException.class, () -> prepare("first"));
        assertEquals(PaymentStatus.CANCELLED, payments.findAll().getFirst().getStatus());
        assertThrows(CheckoutException.class, () -> prepare("first"));
        when(stripe.prepare(any())).thenReturn(new PaymentIntentPort.Intent("pi_next", "requires_payment_method", "next_secret"));
        assertEquals("next_secret", prepare("second").clientSecret());
        assertEquals(2, payments.count());
    }

    @Test void cancellationDuringNetworkCallWithholdsSecretAndPreservesIntentId() {
        reserve();
        when(stripe.prepare(any())).thenAnswer(call -> {
            order.cancel();
            orders.saveAndFlush(order);
            return READY;
        });
        assertThrows(CheckoutException.class, () -> prepare("one"));
        assertEquals("pi_test", payments.findAll().getFirst().getStripeIntentId());
    }

    @Test void serverAmountOnlyAndPrivateHttpResponse() throws Exception {
        reserve();
        String path = "/orders/" + order.getId() + "/payments";
        var alice = jwt().jwt(token -> token.subject("alice")).authorities(new SimpleGrantedAuthority("ROLE_USER"));
        mvc.perform(post(path)).andExpect(status().isUnauthorized());
        mvc.perform(post(path).with(alice).header("Idempotency-Key", "one").contentType("application/json")
                .content("{\"amount\":1}")).andExpect(status().isBadRequest());
        verifyNoInteractions(stripe);
        mvc.perform(post(path).with(alice).header("Idempotency-Key", "one")).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.clientSecret").value("test_secret")).andExpect(jsonPath("$.paymentId").exists());
    }
}
