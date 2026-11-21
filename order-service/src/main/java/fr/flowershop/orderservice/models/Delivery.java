package fr.flowershop.orderservice.models;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "deliveries")
public class Delivery {
    @Id
    private UUID id;
    @Column(name = "order_id", nullable = false, updatable = false)
    private UUID orderId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private DeliveryStatus status = DeliveryStatus.TO_PREPARE;
    @Column(length = 100)
    private String carrier;
    @Column(name = "tracking_number", length = 200)
    private String trackingNumber;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
    @Version
    private Long version;

    protected Delivery() {
    }

    public Delivery(Order order, Instant now) {
        Objects.requireNonNull(order);
        if (order.getStatus() != OrderStatus.PAID) {
            throw new IllegalStateException("La commande doit être payée avant préparation.");
        }
        this.id = UUID.randomUUID();
        this.orderId = order.getId();
        this.createdAt = Objects.requireNonNull(now);
        this.updatedAt = now;
    }

    public void transitionTo(DeliveryStatus next, Instant now) {
        Objects.requireNonNull(now);
        if (!status.canTransitionTo(next) || now.isBefore(updatedAt)) {
            throw new IllegalStateException("Transition de livraison interdite.");
        }
        if (status != next) {
            status = next;
            updatedAt = now;
        }
    }

    public boolean updateTracking(String carrier, String trackingNumber, Instant now) {
        Objects.requireNonNull(now);
        if (now.isBefore(updatedAt)) { throw new IllegalStateException("Date de suivi invalide."); }
        String newCarrier = carrier == null ? this.carrier : ModelChecks.text(carrier, 100);
        String newTracking = trackingNumber == null ? this.trackingNumber : ModelChecks.text(trackingNumber, 200);
        if (Objects.equals(this.carrier, newCarrier) && Objects.equals(this.trackingNumber, newTracking)) { return false; }
        this.carrier = newCarrier;
        this.trackingNumber = newTracking;
        this.updatedAt = now;
        return true;
    }

    public UUID getId() { return id; }
    public UUID getOrderId() { return orderId; }
    public DeliveryStatus getStatus() { return status; }
    public String getCarrier() { return carrier; }
    public String getTrackingNumber() { return trackingNumber; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Long getVersion() { return version; }
}
