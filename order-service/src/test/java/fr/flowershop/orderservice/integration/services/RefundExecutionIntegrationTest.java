package fr.flowershop.orderservice.integration.services;

import fr.flowershop.orderservice.services.RefundExecution;
import fr.flowershop.orderservice.services.RefundRequests;
import fr.flowershop.orderservice.services.CheckoutException;
import org.junit.jupiter.api.Tag;

import fr.flowershop.orderservice.models.*;
import fr.flowershop.orderservice.ports.RefundGateway;
import fr.flowershop.orderservice.repositories.*;
import fr.flowershop.orderservice.support.PostgresTestSupport;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@SpringBootTest(properties = {"flowershop.orders.refunds-enabled=true", "spring.datasource.hikari.maximum-pool-size=2"})
@Tag("integration")
class RefundExecutionIntegrationTest extends PostgresTestSupport {
    @Autowired RefundRequests requests;
    @Autowired RefundExecution execution;
    @Autowired OrderRepository orders;
    @Autowired PaymentRepository payments;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean JwtDecoder decoder;
    @MockitoBean RefundGateway gateway;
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

    @Test void timeoutKeepsApprovedAttemptAndRetryUsesSameId() {
        var request = requests.create(order.getId(), payment.getId(), 1000, "Retour", "key", "alice");
        when(gateway.execute(any())).thenThrow(CheckoutException.unavailable())
                .thenAnswer(call -> {
                    RefundGateway.Attempt attempt = call.getArgument(0);
                    assertEquals(request.id(), attempt.refundId());
                    return new RefundGateway.Result("re_fixture", "succeeded");
                });
        assertThrows(CheckoutException.class, () -> execution.approve(order.getId(), request.id(), "staff"));
        assertEquals(RefundReviewStatus.APPROVED, requests.list(order.getId(), "staff", true).getFirst().reviewStatus());
        var result = execution.approve(order.getId(), request.id(), "staff");
        assertEquals(RefundStatus.SUCCEEDED, result.status());
        verify(gateway, times(2)).execute(any());
    }
}
