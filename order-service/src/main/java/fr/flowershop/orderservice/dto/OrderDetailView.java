package fr.flowershop.orderservice.dto;

import fr.flowershop.orderservice.models.*;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Liste blanche : ni entité JPA, ni identifiant/secret Stripe, ni acteur interne. */
public record OrderDetailView(UUID id, OrderStatus status, String currency, long itemsTotalCents, long totalCents,
                              long shippingCents, List<OrderView.Item> items, Instant createdAt, Instant expiresAt,
                              Long version, DeliveryMode deliveryMode, OrderView.PickupAddress pickupAddress,
                              OrderView.PickupAddress deliveryAddress, List<PaymentView> payments, List<RefundView> refunds, DeliveryView delivery) {
    public static OrderDetailView from(Order order, List<Payment> payments, List<Refund> refunds, Delivery delivery,
                                       boolean includeDeliveryAddress) {
        OrderView view = OrderView.from(order);
        return new OrderDetailView(view.id(), view.status(), view.currency(), order.getItemsTotalCents(), view.totalCents(),
                view.shippingCents(), view.items(), view.createdAt(), view.expiresAt(), view.version(), view.deliveryMode(), view.pickupAddress(),
                includeDeliveryAddress && order.getDeliveryMode() != DeliveryMode.STORE_PICKUP
                        ? OrderView.PickupAddress.from(order.getAddress()) : null,
                payments.stream().map(PaymentView::from).toList(), refunds.stream().map(RefundView::from).toList(),
                delivery == null ? null : DeliveryView.from(delivery));
    }

    public record PaymentView(UUID id, PaymentStatus status, long amountCents, String currency, Instant createdAt) {
        static PaymentView from(Payment payment) {
            return new PaymentView(payment.getId(), payment.getStatus(), payment.getAmountCents(),
                    payment.getCurrency(), payment.getCreatedAt());
        }
    }

    public record RefundView(UUID id, UUID paymentId, RefundStatus status, long amountCents, Instant createdAt) {
        static RefundView from(Refund refund) {
            return new RefundView(refund.getId(), refund.getPaymentId(), refund.getStatus(), refund.getAmountCents(),
                    refund.getCreatedAt());
        }
    }

    public record DeliveryView(UUID id, DeliveryStatus status, String carrier, String trackingNumber, Instant updatedAt) {
        static DeliveryView from(Delivery delivery) {
            return new DeliveryView(delivery.getId(), delivery.getStatus(), delivery.getCarrier(), delivery.getTrackingNumber(),
                    delivery.getUpdatedAt());
        }
    }
}
