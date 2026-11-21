package fr.flowershop.orderservice.support;

import fr.flowershop.orderservice.models.AddressSnapshot;
import fr.flowershop.orderservice.models.Order;
import fr.flowershop.orderservice.models.OrderLineSnapshot;
import fr.flowershop.orderservice.models.Payment;
import fr.flowershop.orderservice.models.PaymentStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class OrderFixtures {

    private OrderFixtures() {
    }

    public static final Instant NOW = Instant.parse("2026-11-17T12:00:00Z");

    public static Order order() {
        return order(List.of(line(2, 1999, 500)));
    }

    public static Order order(List<OrderLineSnapshot> lines) {
        return new Order("keycloak-subject", UUID.randomUUID(), 3, UUID.randomUUID().toString(),
                new AddressSnapshot("Client test", "1 rue Test", "34000", "Montpellier", "FR"),
                lines, 500, NOW, NOW.plusSeconds(1800));
    }

    public static OrderLineSnapshot line(int quantity, long unitPrice, long discount) {
        return new OrderLineSnapshot(UUID.randomUUID(), UUID.randomUUID(), "ROSE-RED", "Rose rouge",
                quantity, unitPrice, new BigDecimal("20.00"), discount);
    }

    public static Payment paidPayment(Order order) {
        Payment payment = new Payment(order, UUID.randomUUID().toString(), NOW);
        payment.attachStripeIntent("pi_" + UUID.randomUUID());
        payment.applyVerifiedStatus(PaymentStatus.SUCCEEDED);
        return payment;
    }
}
