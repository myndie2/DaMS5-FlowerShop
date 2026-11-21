package fr.flowershop.orderservice.models;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class OrderModelTest {
    private static final Instant NOW = Instant.parse("2026-11-17T12:00:00Z");

    static Order order() {
        return order(List.of(line(2, 1999, 500)));
    }

    static Order order(List<OrderLineSnapshot> lines) {
        return new Order("keycloak-subject", UUID.randomUUID(), 3, UUID.randomUUID().toString(),
                new AddressSnapshot("Client test", "1 rue Test", "34000", "Montpellier", "FR"),
                lines, 500, NOW, NOW.plusSeconds(1800));
    }

    static OrderLineSnapshot line(int quantity, long unitPrice, long discount) {
        return new OrderLineSnapshot(UUID.randomUUID(), UUID.randomUUID(), "ROSE-RED", "Rose rouge",
                quantity, unitPrice, new BigDecimal("20.00"), discount);
    }

    static Payment paidPayment(Order order) {
        Payment payment = new Payment(order, UUID.randomUUID().toString(), NOW);
        payment.attachStripeIntent("pi_" + UUID.randomUUID());
        payment.applyVerifiedStatus(PaymentStatus.SUCCEEDED);
        return payment;
    }

    @Test
    void computesExactTotalAndProtectsSnapshotFromCartChanges() {
        List<OrderLineSnapshot> cart = new ArrayList<>(List.of(line(2, 1999, 500)));
        Order order = order(cart);
        cart.clear();
        assertEquals(3498, order.getItemsTotalCents());
        assertEquals(3998, order.getTotalCents());
        assertEquals(OrderStatus.PENDING_PAYMENT, order.getStatus());
        assertEquals("Rose rouge", order.getItems().getFirst().getLabel());
        assertThrows(UnsupportedOperationException.class, () -> order.getItems().clear());
    }

    @Test
    void rejectsEmptyFreeNegativeAndOverflowingOrders() {
        assertThrows(IllegalArgumentException.class, () -> order(List.of()));
        assertThrows(IllegalArgumentException.class, () -> line(0, 100, 0));
        assertThrows(IllegalArgumentException.class, () -> line(1, 100, 101));
        assertThrows(IllegalArgumentException.class, () -> line(1, -1, 0));
        assertThrows(ArithmeticException.class, () -> line(2, Long.MAX_VALUE, 0));
        assertThrows(ArithmeticException.class, () -> order(List.of(line(1, Long.MAX_VALUE, 0))));
        assertThrows(IllegalArgumentException.class, () -> new Order("client", UUID.randomUUID(), 0, "request",
                new AddressSnapshot("Test", "Test", "34000", "Test", "FR"),
                List.of(line(1, 0, 0)), 0, NOW, NOW.plusSeconds(30)));
    }

    @Test
    void validatesAddressVatAndExpirationBeforeBuildingSnapshot() {
        assertThrows(IllegalArgumentException.class,
                () -> new AddressSnapshot("", "rue", "34000", "Montpellier", "FR"));
        assertThrows(IllegalArgumentException.class,
                () -> new AddressSnapshot("Client", "rue", "34000", "Montpellier", "France"));
        assertThrows(IllegalArgumentException.class, () -> new OrderLineSnapshot(UUID.randomUUID(),
                UUID.randomUUID(), "SKU", "Produit", 1, 100, new BigDecimal("100.01"), 0));
        assertThrows(IllegalArgumentException.class, () -> new OrderLineSnapshot(UUID.randomUUID(),
                UUID.randomUUID(), "SKU", "Produit", 1, 100, new BigDecimal("20.001"), 0));
        assertThrows(IllegalArgumentException.class, () -> new Order("client", UUID.randomUUID(), 0, "request",
                new AddressSnapshot("Test", "Test", "34000", "Test", "FR"),
                List.of(line(1, 100, 0)), 0, NOW, NOW));
    }

    @Test
    void convertsCentsWithoutSilentRoundingOrFloatingPoint() {
        assertEquals(1999, Money.toCents(new BigDecimal("19.99")));
        assertEquals(new BigDecimal("19.99"), Money.fromCents(1999));
        assertThrows(ArithmeticException.class, () -> Money.toCents(new BigDecimal("19.999")));
        assertThrows(IllegalArgumentException.class, () -> Money.toCents(new BigDecimal("-0.01")));
        assertThrows(ArithmeticException.class, () -> Money.toCents(new BigDecimal("99999999999999999999")));
    }

    @Test
    void onlyMatchingSucceededPaymentCanConfirmOrder() {
        Order order = order();
        Payment pending = new Payment(order, "attempt", NOW);
        assertThrows(IllegalArgumentException.class, () -> order.confirmPayment(pending));
        assertThrows(IllegalArgumentException.class, () -> order.confirmPayment(paidPayment(order())));
        Payment succeeded = paidPayment(order);
        order.confirmPayment(succeeded);
        order.confirmPayment(succeeded);
        assertEquals(OrderStatus.PAID, order.getStatus());
        assertThrows(IllegalStateException.class, order::cancel);
        assertThrows(IllegalStateException.class, () -> order.expire(NOW.plusSeconds(2000)));
    }

    @Test
    void cancellationAndExpirationAreTerminalAndLateSuccessNeedsCompensation() {
        Order cancelled = order();
        Payment late = paidPayment(cancelled);
        cancelled.cancel();
        cancelled.cancel();
        assertThrows(IllegalStateException.class, () -> cancelled.confirmPayment(late));
        Order expired = order();
        assertThrows(IllegalStateException.class, () -> expired.expire(NOW));
        expired.expire(NOW.plusSeconds(1800));
        assertEquals(OrderStatus.EXPIRED, expired.getStatus());
        assertThrows(IllegalStateException.class, expired::cancel);
    }

    @Test
    void paymentFailureIsRetryableButSuccessCannotBeDowngraded() {
        Payment payment = new Payment(order(), "attempt", NOW);
        assertThrows(IllegalStateException.class, () -> payment.applyVerifiedStatus(PaymentStatus.SUCCEEDED));
        payment.attachStripeIntent("pi_test");
        payment.applyVerifiedStatus(PaymentStatus.FAILED);
        payment.applyVerifiedStatus(PaymentStatus.REQUIRES_ACTION);
        payment.applyVerifiedStatus(PaymentStatus.SUCCEEDED);
        payment.applyVerifiedStatus(PaymentStatus.SUCCEEDED);
        assertThrows(IllegalStateException.class, () -> payment.applyVerifiedStatus(PaymentStatus.FAILED));
        assertThrows(IllegalArgumentException.class, () -> payment.attachStripeIntent("pi_other"));
    }

    @Test
    void refundReviewCanOnlyBeDecidedOnce() {
        Order order = order();
        Refund refund = new Refund(paidPayment(order), "request", 100, "Retour", "customer", NOW);
        assertEquals(RefundReviewStatus.REQUESTED, refund.getReviewStatus());
        refund.review(RefundReviewStatus.APPROVED, "admin", NOW);
        assertEquals(RefundReviewStatus.APPROVED, refund.getReviewStatus());
        assertEquals("admin", refund.getReviewedBy());
        assertThrows(IllegalStateException.class, () -> refund.review(RefundReviewStatus.REJECTED, "admin", NOW));
    }

    @Test
    void refundRequiresSuccessfulPaymentAndTerminalResultCannotRegress() {
        Order order = order();
        Payment unpaid = new Payment(order, "attempt", NOW);
        assertThrows(IllegalStateException.class, () -> new Refund(unpaid, "r", 100, "test", "admin", NOW));
        Payment paid = paidPayment(order);
        assertThrows(IllegalArgumentException.class, () -> new Refund(paid, "r", 0, "test", "admin", NOW));
        assertThrows(IllegalArgumentException.class,
                () -> new Refund(paid, "r", order.getTotalCents() + 1, "test", "admin", NOW));
        Refund refund = new Refund(paid, "r", 100, "test", "admin", NOW);
        refund.attachStripeRefund("re_test");
        refund.applyVerifiedStatus(RefundStatus.SUCCEEDED);
        assertThrows(IllegalStateException.class, () -> refund.applyVerifiedStatus(RefundStatus.PENDING));
    }

    @Test
    void deliveryRequiresPaidOrderAndValidChronologicalTransitions() {
        Order order = order();
        assertThrows(IllegalStateException.class, () -> new Delivery(order, NOW));
        order.confirmPayment(paidPayment(order));
        Delivery delivery = new Delivery(order, NOW);
        assertThrows(IllegalStateException.class, () -> delivery.transitionTo(DeliveryStatus.DELIVERED, NOW));
        delivery.transitionTo(DeliveryStatus.PREPARING, NOW.plusSeconds(5));
        delivery.transitionTo(DeliveryStatus.SHIPPED, NOW.plusSeconds(10));
        assertThrows(IllegalStateException.class, () -> delivery.transitionTo(DeliveryStatus.DELIVERED, NOW));
        delivery.transitionTo(DeliveryStatus.DELIVERED, NOW.plusSeconds(20));
        delivery.transitionTo(DeliveryStatus.RETURNED, NOW.plusSeconds(30));
        assertThrows(IllegalStateException.class, () -> delivery.transitionTo(DeliveryStatus.SHIPPED, NOW.plusSeconds(40)));
    }
}
