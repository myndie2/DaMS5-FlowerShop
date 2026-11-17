package fr.flowershop.orderservice.models;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Structure persistante seulement : aucun relais Kafka n'est activé dans le socle. */
@Entity
@Table(name = "outbox_events")
public class OutboxEvent {
    @Id
    private UUID id;
    @Column(name = "order_id", nullable = false, updatable = false)
    private UUID orderId;
    @Column(name = "event_type", nullable = false, length = 100, updatable = false)
    private String eventType;
    @Column(name = "schema_version", nullable = false, updatable = false)
    private int schemaVersion = 1;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb", updatable = false)
    private Map<String, String> payload;
    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;
    @Column(name = "published_at")
    private Instant publishedAt;
    @Column(nullable = false)
    private int attempts;
    @Version
    private Long version;

    protected OutboxEvent() {
    }

    public OutboxEvent(UUID orderId, String eventType, Map<String, String> payload, Instant occurredAt) {
        this.id = UUID.randomUUID();
        this.orderId = Objects.requireNonNull(orderId);
        this.eventType = ModelChecks.text(eventType, 100);
        this.payload = Map.copyOf(payload);
        this.occurredAt = Objects.requireNonNull(occurredAt);
    }

    public UUID getId() { return id; }
    public UUID getOrderId() { return orderId; }
    public String getEventType() { return eventType; }
    public int getSchemaVersion() { return schemaVersion; }
    public Map<String, String> getPayload() { return Map.copyOf(payload); }
    public Instant getOccurredAt() { return occurredAt; }
    public Instant getPublishedAt() { return publishedAt; }
    public int getAttempts() { return attempts; }
    public Long getVersion() { return version; }
}
