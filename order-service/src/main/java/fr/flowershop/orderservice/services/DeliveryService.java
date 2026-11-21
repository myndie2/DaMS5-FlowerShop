package fr.flowershop.orderservice.services;

import fr.flowershop.orderservice.models.*;
import fr.flowershop.orderservice.repositories.*;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DeliveryService {
    public record Address(String recipient, String addressLine, String postalCode, String city, String countryCode) { }
    public record View(UUID id, UUID orderId, DeliveryStatus status, String carrier, String trackingNumber,
                       Address address, DeliveryMode deliveryMode, long shippingCents, Instant createdAt, Instant updatedAt, Long version) { }
    public record History(DeliveryStatus from, DeliveryStatus to, Instant occurredAt, String carrier, String trackingNumber) { }

    private final OrderRepository orders;
    private final DeliveryRepository deliveries;
    private final RefundRepository refunds;
    private final OutboxEventRepository outbox;
    private final JdbcTemplate db;
    private final Clock clock;
    private final boolean enabled;

    public DeliveryService(OrderRepository orders, DeliveryRepository deliveries, RefundRepository refunds,
                           OutboxEventRepository outbox, JdbcTemplate db, Clock clock,
                           @Value("${flowershop.orders.delivery-enabled:false}") boolean enabled) {
        this.orders = orders; this.deliveries = deliveries; this.refunds = refunds; this.outbox = outbox;
        this.db = db; this.clock = clock; this.enabled = enabled;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void onPaid(Order order) {
        if (enabled && deliveries.findByOrderId(order.getId()).isEmpty()) { create(order, "system"); }
    }

    @Transactional
    public View ensure(UUID orderId, String admin) {
        Order order = orders.lockById(orderId).orElseThrow(DeliveryService::notFound);
        if (order.getStatus() != OrderStatus.PAID) { throw conflict(); }
        Delivery delivery = deliveries.findByOrderId(orderId).orElseGet(() -> create(order, admin));
        return view(order, delivery);
    }

    @Transactional(readOnly = true)
    public View get(UUID orderId, String subject, boolean admin) {
        Order order = orders.findById(orderId).orElseThrow(DeliveryService::notFound);
        if (!admin && !order.getCustomerSubject().equals(subject)) { throw notFound(); }
        return view(order, deliveries.findByOrderId(orderId).orElseThrow(DeliveryService::notFound));
    }

    @Transactional(readOnly = true)
    public List<History> history(UUID orderId, String subject, boolean admin) {
        View delivery = get(orderId, subject, admin);
        return db.query("SELECT old_status,new_status,occurred_at,carrier,tracking_number FROM delivery_history WHERE delivery_id=? ORDER BY occurred_at,id",
                (row, index) -> new History(row.getString(1) == null ? null : DeliveryStatus.valueOf(row.getString(1)),
                        DeliveryStatus.valueOf(row.getString(2)), row.getTimestamp(3).toInstant(), row.getString(4), row.getString(5)), delivery.id());
    }

    @Transactional
    public View transition(UUID orderId, DeliveryStatus next, long expectedVersion, String carrier, String tracking, String actor) {
        Order order = orders.lockById(orderId).orElseThrow(DeliveryService::notFound);
        Delivery delivery = deliveries.findByOrderId(orderId).orElseThrow(DeliveryService::notFound);
        if (order.getStatus() != OrderStatus.PAID || delivery.getVersion() != expectedVersion || next == null) { throw conflict(); }
        if (!delivery.getStatus().canTransitionTo(next)) { throw conflict(); }
        boolean pickup = order.getDeliveryMode() == DeliveryMode.STORE_PICKUP;
        if (pickup && (next == DeliveryStatus.SHIPPED || next == DeliveryStatus.DELIVERED || next == DeliveryStatus.FAILED)
                || !pickup && (next == DeliveryStatus.READY_FOR_PICKUP || next == DeliveryStatus.PICKED_UP)) { throw conflict(); }
        if (pickup && (carrier != null || tracking != null)) {
            throw new CheckoutException(HttpStatus.BAD_REQUEST, "INVALID_TRACKING", "Le retrait en magasin ne possède pas de suivi transporteur.");
        }
        if (carrier != null && (carrier.isBlank() || carrier.length() > 100)
                || tracking != null && (tracking.isBlank() || tracking.length() > 200)) {
            throw new CheckoutException(HttpStatus.BAD_REQUEST, "INVALID_TRACKING", "Suivi invalide.");
        }
        if (next != delivery.getStatus() && (next == DeliveryStatus.SHIPPED
                || next == DeliveryStatus.READY_FOR_PICKUP || next == DeliveryStatus.PICKED_UP)) {
            long refunded = 0;
            for (Refund refund : refunds.findByOrderIdOrderByCreatedAtAscIdAsc(orderId)) {
                if (refund.getStatus() == RefundStatus.SUCCEEDED
                        || refund.getReviewStatus() == RefundReviewStatus.APPROVED && refund.getStatus() == RefundStatus.PENDING) {
                    refunded = Math.addExact(refunded, refund.getAmountCents());
                }
            }
            if (refunded >= order.getTotalCents()) { throw conflict(); }
        }
        DeliveryStatus old = delivery.getStatus();
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        boolean trackingChanged = delivery.updateTracking(carrier, tracking, now);
        if (old == next && !trackingChanged) { return view(order, delivery); }
        delivery.transitionTo(next, now);
        deliveries.saveAndFlush(delivery);
        history(delivery, old, actor, now);
        event(delivery, now, old == next);
        return view(order, delivery);
    }

    private Delivery create(Order order, String actor) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        Delivery delivery = deliveries.saveAndFlush(new Delivery(order, now));
        history(delivery, null, actor, now);
        event(delivery, now, false);
        return delivery;
    }

    private void history(Delivery delivery, DeliveryStatus old, String actor, Instant now) {
        db.update("INSERT INTO delivery_history(delivery_id,old_status,new_status,actor,occurred_at,carrier,tracking_number) VALUES (?,?,?,?,?,?,?)",
                delivery.getId(), old == null ? null : old.name(), delivery.getStatus().name(), actor,
                java.sql.Timestamp.from(now), delivery.getCarrier(), delivery.getTrackingNumber());
    }

    private void event(Delivery delivery, Instant now, boolean trackingOnly) {
        String eventType = trackingOnly ? "delivery.tracking_updated" : "delivery." + delivery.getStatus().name().toLowerCase(java.util.Locale.ROOT);
        outbox.save(new OutboxEvent(delivery.getOrderId(), eventType,
                Map.of("deliveryId", delivery.getId().toString(), "orderId", delivery.getOrderId().toString(), "status", delivery.getStatus().name()), now));
    }

    private static View view(Order order, Delivery delivery) {
        AddressSnapshot a = order.getAddress();
        return new View(delivery.getId(), order.getId(), delivery.getStatus(), delivery.getCarrier(), delivery.getTrackingNumber(),
                a == null ? null : new Address(a.getRecipient(), a.getAddressLine(), a.getPostalCode(), a.getCity(), a.getCountryCode()),
                order.getDeliveryMode(), order.getShippingCents(), delivery.getCreatedAt(), delivery.getUpdatedAt(), delivery.getVersion());
    }

    private static CheckoutException notFound() { return new CheckoutException(HttpStatus.NOT_FOUND, "DELIVERY_NOT_FOUND", "Livraison introuvable."); }
    private static CheckoutException conflict() { return CheckoutException.conflict("DELIVERY_CONFLICT", "Transition de livraison impossible."); }
}
