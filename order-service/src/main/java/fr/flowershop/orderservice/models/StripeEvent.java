package fr.flowershop.orderservice.models;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;

/** Structure d'inbox ; le traitement transactionnel sera ajouté avec les webhooks. */
@Entity
@Table(name = "stripe_events")
public class StripeEvent {
    @Id
    @Column(name = "event_id", length = 255)
    private String eventId;
    @Column(name = "event_type", nullable = false, length = 100, updatable = false)
    private String eventType;
    @Column(name = "stripe_object_id", nullable = false, length = 255, updatable = false)
    private String stripeObjectId;
    @Column(name = "received_at", nullable = false, updatable = false)
    private Instant receivedAt;
    @Column(name = "processed_at")
    private Instant processedAt;

    protected StripeEvent() {
    }

    public StripeEvent(String eventId, String eventType, String stripeObjectId, Instant receivedAt) {
        this.eventId = ModelChecks.text(eventId, 255);
        if (!eventId.startsWith("evt_")) {
            throw new IllegalArgumentException("Identifiant d’événement Stripe invalide.");
        }
        this.eventType = ModelChecks.text(eventType, 100);
        this.stripeObjectId = ModelChecks.text(stripeObjectId, 255);
        this.receivedAt = Objects.requireNonNull(receivedAt);
    }

    public String getEventId() { return eventId; }
    public String getEventType() { return eventType; }
    public String getStripeObjectId() { return stripeObjectId; }
    public Instant getReceivedAt() { return receivedAt; }
    public Instant getProcessedAt() { return processedAt; }
}
